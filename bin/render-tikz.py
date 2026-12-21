#!/usr/bin/env python3
"""Render the article TikZ sidecars to SVG.

A sidecar (`docs/website/articles/images/<article>/fig-NN.tex`) holds one figure's
tikz-cd source *verbatim* — exactly the LaTeX the article carried inline before the
figure became an image. That is what the PDF surface reads back (see
`docs/website/articles/tikz.lua`), so the sidecar must stay verbatim. Rendering it
therefore wraps it into a standalone document first:

  * `\\begin{equation*}`/`\\end{equation*}` become inline math, because the standalone
    class typesets its body in an hbox where display math is illegal
    ("Bad math environment delimiter");
  * the expanded `\\end{tikzcd}` tail the article was pasted with
    (`\\pgfmatrixendrow\\egroup;` / `\\tikzcd@finalize%` / `\\endtikzpicture`) is
    restored to the `\\end{tikzcd}` it expands from;
  * the colors every figure shares (`docs/website/articles/tikz-variables.tex`: `mred`,
    `linkcolor`) are defined in the preamble, so a sidecar uses them without
    `\\definecolor`. The PDF surface defines them through `tikz-header.tex`.

The page is left unpainted and the ink is `--ink` (white by default), because the
website is dark red and black: black line art is invisible on it, and painting the page
would put a plate behind every diagram. `\\tikzset{every node/…{fill=none}}` keeps arrow
labels unbacked for the same reason — nothing opaque sits between the ink and the page.
The PDF surface is untouched by any of this: it reads the sidecar, not the SVG.

    bin/render-tikz.py <file.tex|dir> ...  # at least one .tex file or directory (required)
    bin/render-tikz.py --png …       # also write a raster fallback beside each svg
    bin/render-tikz.py --png --dpi 300 …  # a sharper raster (default 200)
    bin/render-tikz.py --ink black … # for a light page (white ink is invisible on one)
    bin/render-tikz.py --scale 1 …   # svg at print size (default: 2.78, see below)
    bin/render-tikz.py --check …     # exit 1 if a committed svg is out of date
    bin/render-tikz.py -w fig-01.tex  # re-render on every save (Ctrl-C stops) — the
                                       # edit loop: keep this running, edit the .tex, and
                                     # watch the svg change; works from any directory
    bin/render-tikz.py fig-01.tex      # single file: asks "load image in xviewer?" when run
                                     # in a terminal with a display (y = open it)
    bin/render-tikz.py fig-01.tex --open     # skip the question, open it
    bin/render-tikz.py fig-01.tex --no-open  # never ask (scripts/CI)
    bin/render-tikz.py -w --open fig-01.tex  # open once, then follow every save

The viewer is $TIKZ_VIEWER if set, else xviewer, eog, feh, xdg-open (first one found);
`--viewer CMD` overrides. Nothing is ever asked in a batch/directory run, under --check,
or when there is no terminal or display, so CI and container runs stay silent.

pdftocairo writes the svg at *print* size — one user unit per TeX point — so a
`row sep=tiny` diagram lands ~60px wide with ~10px labels, unreadable on screen. The
figures are vector, so the svg's width/height are rescaled (the viewBox is untouched,
so it stays lossless) to 200/72 = 2.78x by default: the size of the 200-dpi raster
preview these figures were checked against. `--scale 1` restores print size. The PDF
is unaffected either way — it reads the sidecar, not the svg.

`pdflatex` + `pdftocairo` are used directly when they are on PATH and TeX finds tikz,
tikz-cd and standalone (a base TeX install has pdflatex without TikZ); otherwise the same
commands run inside a TeX container (`TIKZ_TEX_IMAGE`, default `tikz-mcp:local` — the
image this deployment ships for TikZ rendering; any image with texlive + poppler will
do).
"""
import argparse
import os
import re
import shlex
import shutil
import subprocess
import sys
import tempfile
import time
from pathlib import Path

# no default target: a .tex file or a directory must be given explicitly (see usage)
PREAMBLE = r"""\documentclass[border=4pt]{standalone}
\usepackage{tikz}
\usepackage{tikz-cd}
\usepackage{amsmath,amssymb}
\usepackage{xcolor}
%VARIABLES%
\begin{document}
\color{%INK%}%
\tikzset{every node/.append style={fill=none}}%
"""
VARIABLES = Path(__file__).resolve().parent.parent / 'docs' / 'website' / 'articles' / 'tikz-variables.tex'
EXPANDED_TAIL = re.compile(
    r'(?m)^[ \t]*%[ \t]*\n'
    r'[ \t]*\\pgfmatrixendrow\\egroup;%[ \t]*\n'
    r'[ \t]*\\tikzcd@finalize%[ \t]*\n'
    r'([ \t]*)\\endtikzpicture')


def standalone(tex: str, ink: str) -> str:
    """Wrap a verbatim sidecar into a document the standalone class can typeset."""
    body, tails = EXPANDED_TAIL.subn(lambda m: m.group(1) + '\\end{tikzcd}', tex)
    opens = body.count('\\begin{equation*}')
    assert opens == body.count('\\end{equation*}'), "unbalanced equation* in sidecar"
    body = body.replace('\\begin{equation*}', '$').replace('\\end{equation*}', '$')
    preamble = PREAMBLE.replace('%INK%', ink).replace('%VARIABLES%', VARIABLES.read_text(encoding='utf-8').strip('\n'))
    return preamble + body.strip('\n') + '\n\\end{document}\n'


def host_path(path: Path) -> Path:
    """The path as the DOCKER DAEMON sees it (for -v), not as we see it here.

    Resolve the path itself through its longest mount, not just the repo root:
    the build container mounts the host's target directory over /work/target,
    so a temp build dir under /work/target maps to the host's .docker-target,
    not the host checkout's target directory.
    """
    path = path.resolve()
    try:
        mountinfo = Path('/proc/self/mountinfo').read_text()
    except OSError:
        mountinfo = ''
    best = None
    for line in mountinfo.splitlines():
        fields = line.split()
        if len(fields) > 4 and (path == Path(fields[4]) or path.is_relative_to(Path(fields[4]))):
            if best is None or len(fields[4]) > len(best[0]):
                best = (fields[4], fields[3])
    if best is not None:
        mount, root = best
        mapped = Path(root) / path.relative_to(mount)
        if root.startswith('/'):
            return mapped
    override = os.environ.get('METATRON_HOST_REPO')
    if override and path.is_relative_to(REPO_ROOT):
        return Path(override) / path.relative_to(REPO_ROOT)
    return path


REPO_ROOT = Path(__file__).resolve().parent.parent


def _flat(sidecar: Path, ext: str) -> str:
    """A build-dir name that cannot collide across articles.

    Every article ships fig-01.tex, fig-02.tex … so a FLAT build dir made a multi-directory
    run overwrite one figure with another: `--check docs/website/articles/images` compared
    some figures against a sibling article's svg and reported them "out of date" while the
    same file checked alone was up to date. Keep the article path in the name instead, with
    no leading dot: a skill's sidecar sits under .metatron/skills, and the render loop's
    `*.tex` skips a dotfile, so pdflatex was handed the literal `*.tex`.
    """
    rel = sidecar.relative_to(REPO_ROOT) if sidecar.is_relative_to(REPO_ROOT) else sidecar
    return str(rel.with_suffix(ext)).replace('/', '__').lstrip('.')


def shell(script: str, build: Path) -> subprocess.CompletedProcess:
    # the binaries alone are not enough: a base TeX (Debian's texlive-latex-base) has pdflatex
    # but no TikZ, so ask TeX itself for the packages (kpsewhich exits 1 when any is missing)
    local = (shutil.which('pdflatex') and shutil.which('pdftocairo') and shutil.which('kpsewhich')
             and subprocess.run(['kpsewhich', 'tikz.sty', 'tikz-cd.sty', 'standalone.cls'],
                                capture_output=True).returncode == 0)
    if local:
        return subprocess.run(['sh', '-c', script], cwd=build, capture_output=True, text=True)
    image = os.environ.get('TIKZ_TEX_IMAGE', 'tikz-mcp:local')
    docker = shutil.which('docker') or '/opt/dsh-tools/bin/docker'
    if not Path(docker).exists():
        sys.exit('render-tikz: no pdflatex/pdftocairo on PATH and no docker CLI — '
                 'install texlive + poppler, or set TIKZ_TEX_IMAGE to a TeX image')
    host = host_path(build)
    return subprocess.run(
        [docker, 'run', '--rm', '-v', f'{host}:{host}', '-w', str(host),
         '-u', f'{os.getuid()}:{os.getgid()}', '-e', 'HOME=/tmp', image, 'sh', '-c', script],
        capture_output=True, text=True)


def render(sidecars, build: Path, png: bool, ink: str, dpi: int):
    build.mkdir(parents=True, exist_ok=True)
    for f in build.iterdir():
        if f.is_file():
            f.unlink()
    for sidecar in sidecars:
        (build / _flat(sidecar, '.tex')).write_text(
            standalone(sidecar.read_text(encoding='utf-8'), ink), encoding='utf-8')
    script = ('set -e\n'
              'for f in *.tex; do b=${f%.tex}\n'
              '  pdflatex -interaction=nonstopmode -halt-on-error "$f" > "$b.log" 2>&1\n'
              '  pdftocairo -svg "$b.pdf" "$b.svg"\n'
              # -transp matters as much as the ink colour: a white-on-white raster
              # preview is blank, so the PNG keeps the page transparent too
              + (f'  pdftocairo -png -transp -r {dpi} -singlefile "$b.pdf" "$b"\n' if png else '')
              + 'done\n')
    result = shell(script, build)
    if result.returncode != 0:
        for log in sorted(build.glob('*.log')):
            errors = [l for l in log.read_text(errors='replace').splitlines() if l.startswith('!')]
            if errors:
                print(f'{log.stem}: {errors[0]}', file=sys.stderr)
        sys.exit(f'render-tikz: pdflatex failed\n{result.stdout[-2000:]}\n{result.stderr[-2000:]}')


def scale_svg(path: Path, scale: float) -> None:
    """Rescale the root svg's width/height from the viewBox (so: idempotent, lossless).

    pdftocairo writes the viewBox at print size and this never touches it, so the
    display size is derived from the viewBox — multiplying the *current* width/height
    instead would compound on a re-run of an already-scaled svg.
    """
    if scale == 1:
        return
    text = path.read_text(encoding='utf-8')
    m = re.search(r'\bviewBox="[-\d.]+ [-\d.]+ ([\d.]+) ([\d.]+)"', text)
    if not m:
        return
    width = float(m.group(1)) * scale
    height = float(m.group(2)) * scale
    scaled = re.sub(r'\bwidth="[^"]*"', f'width="{width:g}"', text, count=1)
    scaled = re.sub(r'\bheight="[^"]*"', f'height="{height:g}"', scaled, count=1)
    path.write_text(scaled, encoding='utf-8')


def run_once(sidecars, args) -> int:
    build = Path(tempfile.mkdtemp(prefix='render-tikz.', dir=_build_root()))
    try:
        render(sidecars, build, args.png, args.ink, args.dpi)
        for sidecar in sidecars:
            scale_svg(build / _flat(sidecar, '.svg'), args.scale)
        stale, written = [], 0
        for sidecar in sidecars:
            for ext in (['.svg', '.png'] if args.png else ['.svg']):
                fresh = build / _flat(sidecar, ext)
                committed = sidecar.with_suffix(ext)
                if not fresh.exists():
                    stale.append(str(committed))
                    continue
                if args.check:
                    if not committed.exists() or committed.read_bytes() != fresh.read_bytes():
                        stale.append(str(committed))
                else:
                    shutil.copy2(fresh, committed)
                    written += 1
        if args.check:
            if stale:
                print('out of date:\n  ' + '\n  '.join(stale), flush=True)
                return 1
            print(f'{len(sidecars)} figure(s) up to date', flush=True)
        else:
            print(f'rendered {len(sidecars)} figure(s) -> {written} file(s)', flush=True)
    finally:
        shutil.rmtree(build, ignore_errors=True)
    return 0


def _build_root() -> Path:
    """Where the temporary TeX run happens.

    It MUST stay inside the checkout: the fallback path runs pdflatex inside a container
    with the repo bind-mounted at its host path, so a build dir outside that mount is
    invisible to it (a /tmp working copy used to die with FileNotFoundError). Creating
    ./target when it is missing also makes a fresh clone work.
    """
    root = REPO_ROOT / 'target'
    root.mkdir(parents=True, exist_ok=True)
    return root


VIEWER_CANDIDATES = ('xviewer', 'eog', 'feh', 'xdg-open')


def _viewer_command(args) -> list[str] | None:
    if args.viewer:
        return shlex.split(args.viewer)
    env = os.environ.get('TIKZ_VIEWER')
    if env and env.strip():
        return shlex.split(env)
    for name in VIEWER_CANDIDATES:
        found = shutil.which(name)
        if found:
            return [found]
    return None


def maybe_open_viewer(sidecar: Path, args) -> None:
    """Offer to show the freshly rendered figure.

    Silent (no prompt) when it cannot work: --no-open/--check, a batch or directory run,
    stdin is not a terminal, or no display — so CI and container runs never block on a
    question nobody can answer. --open skips the question.
    """
    if args.no_open or args.check:
        return
    svg = sidecar.with_suffix('.svg')
    if not svg.exists():
        return
    command = _viewer_command(args)
    if command is None:
        print('render-tikz: no image viewer found (set TIKZ_VIEWER=xviewer) — svg not opened',
              file=sys.stderr, flush=True)
        return
    if not args.open:
        if not sys.stdin.isatty() or not (
                os.environ.get('DISPLAY') or os.environ.get('WAYLAND_DISPLAY')):
            return
        name = Path(command[0]).name
        try:
            reply = input(f'load image in {name}? [y/N] ').strip().lower()
        except (EOFError, KeyboardInterrupt):
            return
        if reply not in ('y', 'yes'):
            return
    try:
        subprocess.Popen(command + [str(svg)], stdout=subprocess.DEVNULL,
                         stderr=subprocess.DEVNULL, start_new_session=True)
        print(f'opened {svg} in {Path(command[0]).name}', flush=True)
    except OSError as exc:
        print(f'render-tikz: could not open the viewer ({exc})', file=sys.stderr, flush=True)


def watch(sidecars, args) -> int:
    print(f'watching {len(sidecars)} sidecar(s) — save a .tex to re-render, Ctrl-C to stop',
          flush=True)
    first = True
    while True:
        print(f'[{time.strftime("%H:%M:%S")}] rendering…', flush=True)
        try:
            run_once(sidecars, args)
            if first and len(sidecars) == 1:
                maybe_open_viewer(sidecars[0], args)
        except SystemExit as exc:
            code = exc.code if isinstance(exc.code, int) else 1
            detail = exc.code if isinstance(exc.code, str) else ''
            if detail:
                print(detail, file=sys.stderr, flush=True)
            print(f'render failed (exit {code}); edit the .tex to try again', flush=True)
        try:
            stamps = {p: p.stat().st_mtime for p in sidecars if p.exists()}
            while True:
                time.sleep(0.4)
                changed = [p for p in sidecars if p.exists() and p.stat().st_mtime != stamps.get(p)]
                if changed:
                    break
        except KeyboardInterrupt:
            print('\nstopped', flush=True)
            return 0
        first = False
        print(f'[changed] {", ".join(p.name for p in changed)}', flush=True)


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument('paths', nargs='*',
                        help='.tex sidecar file(s) and/or directory(ies) of .tex sidecars (required)')
    parser.add_argument('--png', action='store_true', help='also write a raster fallback')
    parser.add_argument('--dpi', type=int, default=200, help='raster resolution for --png (default 200)')
    parser.add_argument('--ink', default='white',
                        help='diagram ink colour (default white: the site is dark red and '
                             'black, so black line art is invisible); the page itself is '
                             'never painted, so the background stays transparent')
    parser.add_argument('--scale', type=float, default=200 / 72,
                        help='svg display scale (default 2.78 = 200dpi; 1 = print size)')
    parser.add_argument('--check', action='store_true',
                        help='do not write; fail when a committed svg differs from a fresh render')
    parser.add_argument('-w', '--watch', action='store_true',
                        help='stay running: re-render whenever a given .tex changes (Ctrl-C stops)')
    parser.add_argument('--open', action='store_true',
                        help='open the rendered svg in the image viewer without asking')
    parser.add_argument('--no-open', action='store_true',
                        help='never open a viewer (no prompt; for scripts)')
    parser.add_argument('--viewer', default=None,
                        help='viewer command (default: $TIKZ_VIEWER, else xviewer/eog/feh/xdg-open)')
    args = parser.parse_args()

    if not args.paths:
        parser.error('at least one .tex file or directory is required')
    sidecars = []
    for p in args.paths:
        path = Path(p)
        if path.is_file():
            if path.suffix != '.tex':
                sys.exit(f'render-tikz: not a .tex file: {path}')
            sidecars.append(path)
        elif path.is_dir():
            sidecars.extend(path.rglob('*.tex'))
        else:
            sys.exit(f'render-tikz: no such path: {path}')
    sidecars = sorted(set(sidecars))
    if not sidecars:
        sys.exit('render-tikz: no .tex sidecars found')

    if args.watch:
        return watch(sidecars, args)
    rc = run_once(sidecars, args)
    if rc == 0 and len(sidecars) == 1:
        maybe_open_viewer(sidecars[0], args)
    return rc


if __name__ == '__main__':
    sys.exit(main())
