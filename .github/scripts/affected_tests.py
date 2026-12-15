"""Les tests qu'une pull request doit jouer : seulement ceux que touchent ses changements.

On part des fichiers changés (git diff BASE...HEAD) :
- un fichier Java changé est une classe touchée ;
- une ressource changée (texture, modèle, JSON de données, son) touche les classes Java qui citent
  son nom dans une chaîne ("fmab:homunculus", "textures/entity/lust.png"...) ;
- une classe qui en cite une touchée (son nom simple) est touchée à son tour, sur DEPTH niveaux.
Les classes carrefour (citées par plus de HUB fichiers : Fmab, FmabAttachments, FmabNetwork...) ne
propagent que leurs membres changés : qui cite FmabAttachments n'est touché que s'il cite aussi le
DataSlot qui a changé, et une classe carrefour n'est jamais un relais de la propagation. Ses sous-classes
sont touchées (Lust pour HomunculusEntity), et un membre changé que personne ne cite (aiStep, die, une
méthode privée) touche les scènes et tests qui citent la classe.

Garde-fou : une classe du mod changée qu'aucune scène ne cite directement joue les scènes les plus
proches (jusqu'à REACH niveaux). Si aucune n'est atteignable : pour une classe du client (un rendu, un
écran, que les scènes font tourner sans le citer), toutes les scènes jouent ; pour une autre, aucune
scène ne l'exerce, on le signale et la passe de non-régression la couvre.
Une scène de gametest ou une classe de test est jouée si elle a changé ou cite une classe touchée.

Certains fichiers touchent tout (le build, le socle des scènes ou des tests, le loader, ce script) :
on joue alors tout. Les tests complets tournent de toute façon deux fois par jour sur master (TNR).

Écrit dans GITHUB_OUTPUT (ou affiche) :
  scenes=all | une,liste | none
  tests=all | com.x.ATest,com.y.BTest | none

Usage : python .github/scripts/affected_tests.py [BASE]   (BASE : origin/master par défaut)
"""
import os
import re
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
DEPTH = int(os.environ.get("FMAB_DEPTH", 1))
REACH = 4
HUB = int(os.environ.get("FMAB_HUB", 10))

MAIN_DIRS = ['src/main/java', 'src/client/java', 'fabric/src/main/java', 'fabric/src/client/java']
TEST_DIR = 'src/test/java'
SCENE_DIR = 'fabric/src/gametest/java'

# Ce qui touche tout, pour les scènes et pour les tests.
EVERYTHING = [
    r'^[^/]*\.gradle\.kts$', r'^gradle/', r'^gradle\.properties$', r'^stonecutter\.properties\.toml$',
    r'^versions/', r'^fabric/[^/]*\.gradle\.kts$', r'^fabric/versions/',
    r'^\.github/scripts/affected_tests\.py$',
]
# Ce qui touche toutes les scènes : le socle des scènes, le loader, les mixins, leur workflow.
ALL_SCENES = [
    r'^fabric/src/gametest/java/.*/(RenderShowcase|GametestAsserts|Watchdog)\.java$',
    r'^fabric/src/main/', r'^fabric/src/client/',
    r'^src/main/resources/[^/]*\.json$', r'^src/main/java/.*/mixin/', r'^src/client/java/.*/mixin/',
    r'^\.github/workflows/gametest\.yml$',
]
# Ce qui touche tous les tests : leur socle, leurs cercles partagés, leur workflow.
ALL_TESTS = [
    r'^src/test/java/.*/TestBootstrap\.java$', r'^src/test/resources/', r'^testdata/',
    r'^\.github/workflows/build\.yml$',
]
# Ce qui ne touche aucun test Java : la doc, le site, l'éditeur web, les générateurs (job textures).
NOTHING = [r'\.md$', r'^site/', r'^web/', r'^tools/', r'^\.github/', r'^captures/', r'^cliff']

IDENT = re.compile(r'\b[A-Z][A-Za-z0-9_]*\b')
STRING = re.compile(r'"((?:[^"\\]|\\.)*)"')
WORD = re.compile(r'[a-z0-9_]+')
SCENE = re.compile(r'selected\("([^"]+)"\)')
# Une déclaration de membre : un seul tab d'indentation (le style du dépôt), et son nom avant ( = ; {.
MEMBER = re.compile(r'^\t(?![\t ])(?!return\b|if\b|for\b|while\b|switch\b|case\b|throw\b|//|/?\*|@)'
                    r'[^=;(]*?\b([A-Za-z_]\w*)\s*(?:\(|=|;|\{)')
KEYWORDS = {'static', 'synchronized', 'default', 'class', 'interface', 'enum', 'record', 'new'}


def changed_files(base):
    out = subprocess.run(['git', 'diff', '--name-only', f'{base}...HEAD'], cwd=ROOT,
                         capture_output=True, text=True, check=True).stdout
    return [line.strip() for line in out.splitlines() if line.strip()]


def member_at(lines, index):
    """Le membre (un tab d'indentation) où tombe cette ligne : le précédent, ou le suivant pour un commentaire."""
    line = lines[index] if index < len(lines) else ''
    stripped = line.strip()
    if not line.startswith('\t') and stripped and not stripped.startswith(('import ', 'package ', '//', '/*', '*', '}')):
        return None  # la déclaration de la classe elle-même : toute la classe
    if stripped.startswith(('import ', 'package ')):
        return ''
    comment = not stripped or stripped.startswith(('//', '/*', '*'))
    order = range(index, len(lines)) if comment else range(index, -1, -1)
    for i in order:
        m = MEMBER.match(lines[i])
        if m and m.group(1) not in KEYWORDS:
            return m.group(1)
    return ''


def changed_members(base, rel):
    """Les membres d'une classe que touchent ses lignes changées ; None si toute la classe est touchée."""
    diff = subprocess.run(['git', 'diff', '-U0', f'{base}...HEAD', '--', rel], cwd=ROOT,
                          capture_output=True, text=True, check=True).stdout
    old = subprocess.run(['git', 'show', f'{base}:{rel}'], cwd=ROOT, capture_output=True, text=True)
    if old.returncode != 0:
        return None  # une classe nouvelle
    old_lines = old.stdout.splitlines()
    new_lines = (ROOT / rel).read_text(encoding='utf-8').splitlines()
    members = set()
    for m in re.finditer(r'^@@ -(\d+)(?:,(\d+))? \+(\d+)(?:,(\d+))? @@', diff, re.M):
        o, oc, n, nc = int(m.group(1)), int(m.group(2) or 1), int(m.group(3)), int(m.group(4) or 1)
        spans = [(old_lines, o, oc), (new_lines, n, nc)]
        for lines, start, count in spans:
            for k in range(count):
                name = member_at(lines, start - 1 + k)
                if name is None:
                    return None
                if name:
                    members.add(name)
    return members


def matches(path, patterns):
    return any(re.search(p, path) for p in patterns)


def java_files(directory):
    base = ROOT / directory
    return sorted(base.rglob('*.java')) if base.exists() else []


def code_of(text):
    """Le code sans les lignes package / import, qui citent les paquets et non les classes."""
    return '\n'.join(line for line in text.splitlines() if not line.startswith(('package ', 'import ')))


class Source:
    def __init__(self, path):
        self.path = path
        self.rel = path.relative_to(ROOT).as_posix()
        self.name = path.stem
        text = path.read_text(encoding='utf-8')
        code = code_of(text)
        self.refs = set(IDENT.findall(code)) - {self.name}
        # Les fichiers qu'importe la classe comptent aussi : leur nom simple, en fin d'import.
        self.refs |= {m.group(1) for m in re.finditer(r'^import (?:static )?[\w.]*\.([A-Z]\w*)', text, re.M)}
        self.tokens = set(re.findall(r'\b\w+\b', code))
        self.words = set()
        for literal in STRING.findall(code):
            self.words |= set(WORD.findall(literal.lower()))
        self.scenes = SCENE.findall(text)
        self.parents = set(re.findall(r'\bextends\s+([A-Z]\w*)', code))
        # Pour une classe carrefour : les classes que cite chacun de ses membres.
        self.members = {}
        current = None
        for line in code.splitlines():
            m = MEMBER.match(line)
            if m and m.group(1) not in KEYWORDS:
                current = m.group(1)
            if current:
                self.members.setdefault(current, set()).update(IDENT.findall(line))


class Index:
    """Toutes les sources du dépôt, lues une fois."""

    def __init__(self):
        self.mains = [Source(p) for d in MAIN_DIRS for p in java_files(d)]
        self.tests = [Source(p) for p in java_files(TEST_DIR)]
        self.scenes = [Source(p) for p in java_files(SCENE_DIR)]
        self.everyone = self.mains + self.tests + self.scenes
        self.by_rel = {s.rel: s for s in self.everyone}
        self.by_name = {s.name: s for s in self.mains}
        refcount = {}
        for source in self.everyone:
            for name in source.refs:
                refcount[name] = refcount.get(name, 0) + 1
        self.hubs = {s.name for s in self.mains if refcount.get(s.name, 0) > HUB}


def plan(index, changed, base='origin/master', depth=DEPTH):
    """Les scènes (noms) et les tests (classes) que touchent ces fichiers ; 'all' pour tout."""
    every = any(matches(f, EVERYTHING) for f in changed)
    all_scenes = every or any(matches(f, ALL_SCENES) for f in changed)
    all_tests = every or any(matches(f, ALL_TESTS) for f in changed)
    mains, tests, scenes, hubs = index.mains, index.tests, index.scenes, index.hubs

    touched = set()
    hub_members = {}
    for f in changed:
        if f in index.by_rel:
            name = index.by_rel[f].name
            members = changed_members(base, f) if name in hubs and f.endswith('.java') else None
            if members is None:
                touched.add(name)
            else:
                hub_members[name] = members
        elif f.endswith('.java') or matches(f, NOTHING) or f.endswith('.json') and '/lang/' in f:
            continue
        else:
            # Une ressource : les classes qui citent son nom.
            stem = Path(f).stem.lower()
            touched |= {s.name for s in index.everyone if stem in s.words}
    # Les langues : les tests qui les lisent (clés fr/en, exemples du traité) suffisent.
    if any('/lang/' in f for f in changed):
        touched |= {s.name for s in tests if 'lang' in s.words or 'fr_fr' in s.words or 'en_us' in s.words}

    # Une classe carrefour qui cite une classe touchée : ses membres qui la citent sont touchés
    # (FmabEntities.GLUTTONY pour GluttonyEntity).
    for hub in hubs:
        source = index.by_name[hub]
        for member, idents in source.members.items():
            if idents & touched:
                hub_members.setdefault(hub, set()).add(member)

    # Une classe carrefour changée : ses sous-classes sont touchées ; si personne ne cite ses membres
    # changés (une méthode appelée par le jeu, une méthode privée), qui la cite est touché.
    whole = set()
    for hub, members in hub_members.items():
        touched |= {s.name for s in mains if hub in s.parents}
        cited = any(hub in s.refs and members & s.tokens for s in index.everyone if s.name != hub)
        if not cited:
            whole.add(hub)

    def via_hub(source):
        return any(h in source.refs and members & source.tokens for h, members in hub_members.items())

    def hit(source):
        return (source.rel in changed or source.name in touched or bool(source.refs & touched)
                or via_hub(source) or bool(source.refs & whole))

    # Une classe carrefour touchée en entier touche ceux qui la citent, mais ne relaie pas plus loin.
    relays = touched - hubs
    first = {s.name for s in mains if bool(s.refs & touched) or via_hub(s)} - hubs
    frontier = (first | relays) - touched
    touched |= frontier
    for _ in range(depth - 1):
        for hub in hubs:
            for member, idents in index.by_name[hub].members.items():
                if idents & frontier:
                    hub_members.setdefault(hub, set()).add(member)
        frontier = {s.name for s in mains if s.refs & frontier or via_hub(s)} - touched - hubs
        touched |= frontier

    if all_scenes:
        scene_list = 'all'
    else:
        scene_list = ','.join(sorted({n for s in scenes if hit(s) for n in s.scenes}))
    if all_tests:
        test_list = 'all'
    else:
        picked = [s for s in tests if s.name != 'TestBootstrap' and hit(s) and s.name.endswith('Test')]
        test_list = ','.join(sorted(s.rel[len(TEST_DIR) + 1:-len('.java')].replace('/', '.') for s in picked))
    return scene_list, test_list


def select(changed, base):
    """Le choix final, avec le garde-fou : une classe du mod qui ne mène à aucune scène les joue toutes."""
    index = Index()
    scenes, tests = plan(index, changed, base)
    blind = []
    if scenes != 'all':
        picked = set(filter(None, scenes.split(',')))
        for f in changed:
            if not (f.endswith('.java') and any(f.startswith(d + '/') for d in MAIN_DIRS) and (ROOT / f).exists()):
                continue
            for depth in range(DEPTH, REACH + 1):
                near = plan(index, [f], base, depth)[0]
                if near:
                    picked |= set(near.split(','))
                    break
            else:
                blind.append(f)
        client = [f for f in blind if '/client/' in f]
        scenes = 'all' if client else ','.join(sorted(picked))
    return scenes or 'none', tests or 'none', blind


def main():
    base = sys.argv[1] if len(sys.argv) > 1 else 'origin/master'
    try:
        changed = changed_files(base)
    except subprocess.CalledProcessError:
        # Pas de base commune : dans le doute, tout.
        changed = None
    scenes, tests, blind = ('all', 'all', []) if changed is None else select(changed, base)
    lines = [f'scenes={scenes}', f'tests={tests}']
    output = os.environ.get('GITHUB_OUTPUT')
    if output:
        with open(output, 'a', encoding='utf-8') as fh:
            fh.write('\n'.join(lines) + '\n')
    summary = os.environ.get('GITHUB_STEP_SUMMARY')
    if summary:
        with open(summary, 'a', encoding='utf-8') as fh:
            fh.write('### Tests ciblés\n\n')
            fh.write(f'- Scènes : `{scenes}`\n')
            fh.write(f'- Tests unitaires : `{tests}`\n')
            for f in blind:
                fh.write(f'- `{f}` : aucune scène ne la cite' + (' (client : toutes les scènes jouent)' if '/client/' in f else '') + '\n')
    print('\n'.join(lines))
    for f in blind:
        print(f'{f} : aucune scène ne la cite' + (' (client : toutes les scènes jouent)' if '/client/' in f else ''))


if __name__ == '__main__':
    main()
