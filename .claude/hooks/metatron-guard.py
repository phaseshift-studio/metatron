#!/usr/bin/env python3
"""metatron-guard: a PreToolUse seatbelt for the rules in AGENTS.md.

Exit 2 blocks the tool call and shows stderr to Claude; exit 0 lets it through.
Any other failure exits 1, which Claude Code reports without blocking, so the
guard fails open, never shut. It sees Bash, the file-edit tools and the MCP eval
tools (denied outright: the live server is probed with bin/wsplus): a write
that goes around them (a shell redirect, an mtron mfs: write, an IDE bridge) is
not covered. It is a seatbelt, not a sandbox.

Git: an agent may do as it pleases inside its own worktree. Never git on main:
no git command whose repository is the main checkout, and nothing that moves the
main branch from anywhere. The stash, .git/config and the worktree list are
shared with main, so they count as main.

Test: python3 .claude/hooks/metatron-guard-test.py — .claude/ is shared only for settings.json and this
guard, so a worktree has a copy.
"""
import json
import os
import re
import shlex
import sys

MAIN_BRANCH = "main"
SHARED = "is shared by main and every worktree"
MOVES_MAIN = "the main branch is Marko's to move"


def deny(reason):
    print(f"blocked: {reason}", file=sys.stderr)
    sys.exit(2)


def checkout_of(path):
    """The checkout holding path, and whether it is a linked worktree (its .git is a file)."""
    path = os.path.realpath(path)
    while not os.path.exists(os.path.join(path, ".git")):
        if os.path.dirname(path) == path:
            return None, False
        path = os.path.dirname(path)
    return path, os.path.isfile(os.path.join(path, ".git"))


def main_checkout_of(path):
    """The main checkout of the repository holding path; a worktree's .git file names it."""
    root, linked = checkout_of(path)
    if not linked:
        return root
    with open(os.path.join(root, ".git")) as f:
        git_dir = os.path.join(root, f.read().split("gitdir:", 1)[1].strip())
    with open(os.path.join(git_dir, "commondir")) as f:
        return os.path.dirname(os.path.realpath(os.path.join(git_dir, f.read().strip())))


def names_main(refspec):
    """True when a refspec's destination is main: main, +main, HEAD:main, x:refs/heads/main, :main."""
    return re.fullmatch(rf"\+?(?:[^:]*:)?(?:refs/heads/)?{MAIN_BRANCH}", refspec) is not None


def simple_commands(command):
    """Split a shell command line into its simple commands, each a list of words."""
    command = re.sub(r"<<-?\s*(['\"]?)(\w+)\1[^\n]*\n.*?^\s*\2\s*$", "", command, flags=re.S | re.M)  # heredocs are data
    command = command.replace("$(", " ; ( ").replace("`", " ; ").replace("\n", " ; ")
    lexer = shlex.shlex(command, posix=True, punctuation_chars=True)
    lexer.whitespace_split = True
    try:
        tokens = list(lexer)
    except ValueError:  # an unbalanced quote: fall back to plain words
        tokens = command.split()
    words = []
    for token in tokens:
        if token and set(token) <= set(";&|()"):
            if words:
                yield words
            words = []
        else:
            words.append(token)
    if words:
        yield words


def expand(word, shell_vars):
    """$VAR, ${VAR} and a leading ~, from the command's own assignments first, then the environment."""
    known = {**os.environ, **shell_vars}
    return os.path.expanduser(re.sub(r"\$\{?(\w+)\}?", lambda m: known.get(m.group(1), m.group(0)), word))


def check_git(args, env, here, main_root):
    """Block git on main, git that moves main, and git on the state main shares with every worktree."""
    target, git_dir, work_tree = here, env.get("GIT_DIR"), env.get("GIT_WORK_TREE")
    i = 0
    while i < len(args) and args[i].startswith("-"):
        option, value = args[i], (args[i + 1] if i + 1 < len(args) else "")
        if option == "-C":
            target = os.path.join(target, os.path.expanduser(value))
        elif option == "--git-dir" or option.startswith("--git-dir="):
            git_dir = value if option == "--git-dir" else option.split("=", 1)[1]
        elif option == "--work-tree" or option.startswith("--work-tree="):
            work_tree = value if option == "--work-tree" else option.split("=", 1)[1]
        i += 2 if option in ("-C", "-c", "--git-dir", "--work-tree", "--namespace", "--config-env") else 1
    sub, rest = (args[i], args[i + 1:]) if i < len(args) else ("", [])
    words = [a for a in rest if not a.startswith("-")]

    def on_main(path):
        root, linked = checkout_of(path)
        return main_root is not None and root == main_root and not linked

    # Bootstrap an agent checkout using the exact creation form authorized in AGENTS.md.
    if (i == 2 and args[0] == "-C" and os.path.realpath(target) == main_root
            and not git_dir and not work_tree and sub == "worktree" and len(rest) == 5
            and rest[:2] == ["add", "-b"] and rest[4] == MAIN_BRANCH
            and rest[2] != MAIN_BRANCH and all(arg and not arg.startswith("-") for arg in rest[2:4])):
        return

    if on_main(target) or (work_tree and on_main(os.path.join(target, work_tree))) or (
            git_dir and main_root and os.path.realpath(os.path.join(target, git_dir)) == os.path.join(main_root, ".git")):
        deny(f"git never runs on main ({main_root}); work in your worktree and read main from there "
             f"(git log main, git diff main...HEAD)")
    if sub == "stash":
        deny(f"the stash {SHARED}; park work in a WIP commit on your branch")
    if sub == "worktree" and words[:1] != ["list"]:
        deny(f"the worktree list {SHARED}; leave adding and removing worktrees to whoever made them")
    if sub == "config":
        first = words[0] if words else ""
        reading = first in ("get", "list") or {"--get", "--get-all", "--get-regexp", "--get-urlmatch", "--list", "-l"} & set(rest)
        writing = first in ("set", "unset", "rename-section", "remove-section", "edit") or len(words) >= 2 or {
            "--unset", "--unset-all", "--add", "--replace-all", "--rename-section", "--remove-section", "-e", "--edit"} & set(rest)
        if writing and not reading:
            deny(f"git config writes the .git/config that {SHARED}")
    if sub == "push" and (not words[1:] or {"--all", "--mirror"} & set(rest) or any(names_main(w) for w in words[1:])):
        deny("push names its branch, and never main: git push origin <your-branch>")
    if sub in ("update-ref", "symbolic-ref") and f"refs/heads/{MAIN_BRANCH}" in rest:
        deny(MOVES_MAIN)
    if sub == "branch" and MAIN_BRANCH in words and {
            "-f", "--force", "-d", "-D", "--delete", "-m", "-M", "--move", "-c", "-C", "--copy"} & set(rest):
        deny(MOVES_MAIN)
    if sub == "fetch" and any(re.search(rf":(?:refs/heads/)?{MAIN_BRANCH}$", w) for w in words):
        deny(MOVES_MAIN)
    if sub in ("checkout", "switch") and "--ignore-other-worktrees" in rest:
        deny("main is checked out in the main checkout; a second checkout would land your commits on it")


def check_bash(command, here, main_root, shell_vars=None):
    """Walk the simple commands in order, following cd and variables, and check each one."""
    shell_vars = dict(shell_vars or {})
    for words in simple_commands(command):
        env, i = {}, 0
        while i < len(words):
            word = os.path.basename(words[i])
            if re.match(r"[A-Za-z_]\w*=", words[i]):
                key, value = words[i].split("=", 1)
                env[key] = expand(value, shell_vars)
            elif word in ("env", "nice", "nohup", "time", "exec", "command", "timeout", "export", "declare", "local", "readonly"):
                i += 1
                while i < len(words) and (words[i].startswith("-") or (word == "timeout" and re.fullmatch(r"[\d.]+[smhd]?", words[i]))):
                    i += 1
                continue
            else:
                break
            i += 1
        if i == len(words):
            shell_vars.update(env)  # a bare assignment or export sets a variable for the commands after it
            continue
        name, args = os.path.basename(words[i]), [expand(a, {**shell_vars, **env}) for a in words[i + 1:]]
        shell_c = next((k for k, a in enumerate(args[:-1]) if re.fullmatch(r"-[a-z]*c[a-z]*", a)), None)
        if name in ("cd", "pushd"):
            if not args or args[0] != "-":
                here = os.path.join(here, os.path.expanduser(args[0] if args else "~"))
        elif name in ("bash", "sh", "zsh") and shell_c is not None:
            check_bash(args[shell_c + 1], here, main_root, shell_vars)
        elif name in ("mvn", "mvnw", "javac"):
            deny("agents build with bin/metatron-docker build ..., never mvn, mvnw or javac on the host (AGENTS.md, Absolute Rules)")
        elif name == "git":
            check_git(args, {**shell_vars, **env}, here, main_root)
        elif name in ("pkill", "killall") and any("java" in a for a in args):
            deny("that would kill the live server's java process (AGENTS.md, Build & Test)")
        elif name == "docker" and "metatron" in args and (args[1:] if args[:1] == ["container"] else args)[:1] in (
                ["stop"], ["kill"], ["rm"], ["restart"]):
            deny("the metatron container is the live server; leave it running (AGENTS.md, Build & Test)")
        elif name == "metatron-docker" and args[:1] == ["dev"] and env.get("DRY_RUN") != "1":
            deny("bin/metatron-docker dev recreates the metatron container, which is the live server (AGENTS.md, Build & Test)")


def built_skill_file(root, rel):
    """True when the docs build writes docs/website/<rel> under skills/: a file in docs/skills/ mirrors it (an .html
    renders from its .md), or it is the bundled bin/wsplus. A skill asset with no source there is hand-maintained."""
    mirror = f"{root}/docs/{rel}"
    stem, ext = os.path.splitext(mirror)
    return os.path.exists(mirror) or (ext == ".html" and os.path.exists(stem + ".md")) or os.path.basename(rel) == "wsplus"


def check_edit(path):
    """Block edits to what the build regenerates under docs/website/, and ask before touching the adocs."""
    if not path:
        return
    match = re.search(r"^(.*?)/docs/website/(.+)$", os.path.realpath(path))  # .metatron/skills links into docs/website
    if not match:
        return
    root, rel = match.groups()
    if rel.startswith("adoc/"):
        print(json.dumps({"hookSpecificOutput": {
            "hookEventName": "PreToolUse", "permissionDecision": "ask",
            "permissionDecisionReason": "docs/website/adoc/ is Marko's to change; approve only if he asked for this edit"}}))
        sys.exit(0)
    sources = {"skills/": "docs/skills/", "asciinema/": "docs/asciinema/",
               "instset/": "the instruction sets in src/ (InstSetDocGenerator)",
               "lib/": "the repository's lib/ (the pom's copy, plus ModulePageGenerator's pages)",
               "highlight/languages/mtron.min.js": "conf/nanorc/mtron.nanorc (NanorcToHljs)",
               "install.sh": "dist/curl/install.sh", "compose.yaml": "dist/docker/compose.yaml"}
    for generated, source in sources.items():
        if rel == generated or (generated.endswith("/") and rel.startswith(generated)):
            if generated == "skills/" and not built_skill_file(root, rel):
                return  # e.g. drstynx.boot.mtron: no source under docs/skills/, and the build copies no assets
            if os.path.basename(rel) == "wsplus":
                deny(f"docs/website/{rel} is the build's copy of bin/wsplus; edit bin/wsplus instead")
            deny(f"docs/website/{rel} is rebuilt from {source} on every build; edit that instead")
    name, ext = os.path.splitext(rel)
    if ext in (".md", ".html") and name.startswith("articles/") and os.path.exists(f"{root}/docs/{name}.md"):
        deny(f"docs/website/{rel} is rendered from docs/{name}.md on every build; edit that instead")
    if ext == ".html" and "/" not in name and os.path.exists(f"{root}/docs/website/adoc/{name}.adoc"):
        deny(f"docs/website/{rel} is rendered from docs/website/adoc/{name}.adoc on every build; edit that instead")


def run():
    data = json.load(sys.stdin)
    given = data.get("tool_input") or {}
    cwd = data.get("cwd") or os.getcwd()
    if re.fullmatch(r"mcp__(?:mtron|metatron)__\w*eval_mtron", data.get("tool_name") or ""):
        deny("the live server is probed with bin/wsplus under a timeout, never the MCP eval tool, whose bridge hangs: "
             "timeout 60 bin/wsplus -e '<expr>' 'ws://192.168.1.61:8555/mtron?out=application/x-mtron-ui'")
    if data.get("tool_name") == "Bash":
        command = given.get("command", "")
        if re.search(r"-Dtest=\S*#['\"]?(?=[\s,]|$)", command, re.M):
            deny("-Dtest=Class# with no method runs the whole suite; name the method or drop the #")
        check_bash(command, cwd, main_checkout_of(os.environ.get("CLAUDE_PROJECT_DIR") or cwd))
    else:
        check_edit(given.get("file_path") or given.get("notebook_path") or "")


if __name__ == "__main__":
    run()
