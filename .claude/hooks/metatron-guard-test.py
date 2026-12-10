#!/usr/bin/env python3
"""Table test for metatron-guard.py. Run: python3 .claude/hooks/metatron-guard-test.py

Builds a throwaway repository layout (a main checkout whose .git is a directory and a linked
worktree whose .git file points back into it), so no real git and no real checkout is touched.
"""
import json
import os
import subprocess
import sys
import tempfile

GUARD = os.path.join(os.path.dirname(os.path.abspath(__file__)), "metatron-guard.py")


def run(tool, given, cwd, project):
    payload = {"hook_event_name": "PreToolUse", "tool_name": tool, "tool_input": given, "cwd": cwd}
    result = subprocess.run([sys.executable, GUARD], input=json.dumps(payload), capture_output=True, text=True,
                            env={**os.environ, "CLAUDE_PROJECT_DIR": project})
    return ("ask" if result.returncode == 0 and '"ask"' in result.stdout else result.returncode), result.stderr.strip()


with tempfile.TemporaryDirectory() as tmp:
    main = os.path.join(os.path.realpath(tmp), "metatron")
    wt = os.path.join(main, ".claude", "worktrees", "span-unroll")
    git_dir = os.path.join(main, ".git", "worktrees", "span-unroll")
    web = os.path.join(wt, "docs", "website")
    for d in (git_dir, f"{main}/ref/tinkerpop/.git", f"{wt}/docs/articles", f"{wt}/.metatron", f"{web}/adoc",
              f"{web}/skills/mtron"):
        os.makedirs(d)
    with open(f"{wt}/.git", "w") as f:
        f.write(f"gitdir: {git_dir}\n")
    with open(f"{git_dir}/commondir", "w") as f:
        f.write("../..\n")
    os.makedirs(f"{wt}/docs/skills/mtron/references")
    for path in (f"{wt}/docs/articles/stream-ring-theory.md", f"{web}/adoc/index.adoc",
                 f"{wt}/docs/skills/mtron/SKILL.md", f"{wt}/docs/skills/mtron/references/m-instset-mtron.md"):
        open(path, "w").close()
    os.symlink("../docs/website/skills", f"{wt}/.metatron/skills")

    def bash(command, cwd=wt):
        return "Bash", {"command": command}, cwd

    def edit(path, tool="Edit"):
        return tool, {"file_path": path, "old_string": "{0}", "new_string": "id()", "content": "id()"}, wt

    cases = [
        # git inside the agent's own worktree is the agent's business
        (0, bash("git status")),
        (0, bash('git add -A && git commit -m "feat(span): unroll along the container axis"')),
        (0, bash("git rebase main")),
        (0, bash("git log --oneline main..HEAD")),
        (0, bash("git reset --hard HEAD~1")),
        (0, bash("git push -u origin claude/span-unroll")),
        (0, bash("git push origin main-docs")),
        (0, bash("git config --get user.email")),
        (0, bash("git config get user.name")),
        (0, bash("git branch -D old-wip")),
        (0, bash("git fetch origin")),
        (0, bash("git worktree list")),
        (0, bash(f"git -C {main} worktree add -b codex/example {tmp}/example main", cwd=main)),
        (2, bash(f"git -C {main} worktree add -B codex/example {tmp}/example main")),
        (2, bash(f"git -C {main} worktree add -b main {tmp}/example main")),
        (2, bash(f"git -C {main} worktree add -b codex/example {tmp}/example HEAD")),
        (2, bash(f"git -C {main} worktree add -b codex/example --force main")),
        (2, bash(f"git -C {main} worktree remove {tmp}/example")),
        (0, bash(f"git -C {main}/ref/tinkerpop log -1")),  # a nested clone is not main
        (0, bash('grep -rn "git stash" docs/')),
        (0, bash("cat > .docker-target/commit-msg.txt <<'EOF'\ngit stash pop\nEOF")),
        # never git on main, however it is reached
        (2, bash("git status", cwd=main)),
        (2, bash("git log -1", cwd=f"{main}/src")),
        (2, bash(f"git -C {main} merge --ff-only claude/span-unroll")),
        (2, bash(f"cd {main} && git status")),
        (2, bash("cd ../../.. && git log")),
        (2, bash(f"git --git-dir={main}/.git log")),
        (2, bash(f"GIT_DIR={main}/.git git log")),
        (2, bash(f'bash -lc "git -C {main} commit -m wip"')),
        (2, bash(f"echo $(git -C {main} rev-parse HEAD)")),
        (2, bash('git commit -m "an unbalanced quote', cwd=main)),
        (2, bash(f"MAIN={main}; git -C $MAIN log")),
        (2, bash(f'export MAIN={main} && cd "${{MAIN}}/src" && git status')),
        (2, bash(f"GIT_DIR={main}/.git; export GIT_DIR; git log")),
        # never move main from a worktree either
        (2, bash("git push origin HEAD:main")),
        (2, bash("git push origin main")),
        (2, bash("git push origin :main")),
        (2, bash("git push --delete origin main")),
        (2, bash("git push --mirror origin")),
        (2, bash("git push")),
        (2, bash("git update-ref refs/heads/main HEAD")),
        (2, bash("git symbolic-ref HEAD refs/heads/main")),
        (2, bash("git checkout --ignore-other-worktrees main")),
        (2, bash("git branch -f main HEAD")),
        (2, bash("git fetch . HEAD:main")),
        # state main shares with every worktree
        (2, bash("git stash push -m wip")),
        (2, bash("git config user.name dr-stynx")),
        (2, bash("git config alias.g get")),
        (2, bash("git worktree remove ../lucid-wing")),
        # builds go through bin/metatron-docker
        (2, bash("./mvnw -o -B test")),
        (2, bash('MAVEN_OPTS="-Xmx4g -Xms512m" mvn test')),
        (2, bash("timeout 600 javac -d out Machine.java")),
        (0, bash("bin/metatron-remote --host ginger.local mvn clean install")),
        (0, bash("grep -n mvn pom.xml")),
        (2, bash("bin/metatron-docker build test -Dtest=NoObjTest#")),
        (2, bash("bin/metatron-docker build test -Dtest='NoObjTest#'")),
        (2, bash("bin/metatron-docker build test -Dtest=NoObjTest#testZero,InstTest#")),
        (0, bash("bin/metatron-docker build test -Dtest=NoObjTest#testZero,InstTest")),
        # the live server
        (2, bash("bin/metatron-docker dev")),
        (0, bash("DRY_RUN=1 bin/metatron-docker dev")),
        (2, bash("docker rm -f metatron")),
        (2, bash("docker container stop metatron")),
        (0, bash("docker logs metatron")),
        (2, bash("pkill -f java")),
        # what the build regenerates under docs/website/
        (2, edit(f"{web}/skills/mtron/SKILL.md")),
        (2, edit(f"{wt}/.metatron/skills/mtron/SKILL.md")),  # through the symlink
        (0, edit(f"{wt}/docs/skills/mtron/SKILL.md")),
        ("ask", edit(f"{web}/adoc/index.adoc")),
        (0, edit(f"{web}/includes/footer.html")),
        (0, edit(f"{web}/css/metatron.css")),
        (2, edit(f"{web}/articles/stream-ring-theory.html")),
        (2, edit(f"{web}/articles/stream-ring-theory.md", tool="Write")),
        (0, edit(f"{web}/articles/stream-ring-theory.pdf")),
        (0, edit(f"{web}/articles/images/stream-ring-theory/fig-01.tex")),
        (0, edit(f"{web}/articles/tikz.lua")),
        (2, edit(f"{web}/index.html")),
        (0, edit(f"{web}/404.html")),
        (2, edit(f"{web}/install.sh")),
        (2, edit(f"{web}/compose.yaml")),
        (2, edit(f"{web}/highlight/languages/mtron.min.js")),
        (0, edit(f"{web}/highlight/languages/java.min.js")),
        (2, edit(f"{web}/instset/m.html")),
        (2, edit(f"{web}/lib/phaseshift/mtrx/mtrx.instset.mtron")),  # the build's copy of lib/
        (2, edit(f"{web}/lib/phaseshift/mtrx/index.html", tool="Write")),  # ModulePageGenerator's page
        (0, edit(f"{wt}/lib/phaseshift/mtrx/mtrx.instset.mtron")),  # the module itself
        (0, edit(f"{web}/js/vendor/asciinema-player/asciinema-player.css")),  # vendored, kept by hand
        (2, edit(f"{web}/asciinema/dist-move.cast", tool="Write")),
        (0, edit(f"{wt}/src/main/java/studio/phaseshift/metatron/BootLoader.java")),
        # a skill file is build output only when the build writes it
        (2, edit(f"{web}/skills/mtron/references/m-instset-mtron.md")),
        (2, edit(f"{web}/skills/mtron/references/m-instset-mtron.html")),  # rendered from its .md
        (2, edit(f"{web}/skills/mtron/scripts/wsplus")),  # the build's copy of bin/wsplus
        (0, edit(f"{web}/skills/drstynx/assets/drstynx.boot.mtron")),  # no source under docs/skills/
        (0, edit(f"{wt}/.metatron/skills/drstynx/assets/drstynx.boot.mtron")),  # the same, through the symlink
        # the live server is probed with bin/wsplus, never the MCP eval tools
        (2, ("mcp__mtron__m_web_mcp_mcp_mtron_eval_mtron", {"mtron": "{5,3,9}.order()"}, wt)),
        (2, ("mcp__metatron__m_web_mcp_mcp_mtron_eval_mtron", {"mtron": "{5,3,9}.order()"}, wt)),
        (0, ("mcp__mtron__m_web_mcp_mcp_mtron_list_space", {"pattern": "/a/#"}, wt)),
    ]
    failures = 0
    for expected, (tool, given, cwd) in cases:
        got, stderr = run(tool, given, cwd, main)
        if got != expected:
            failures += 1
            print(f"FAIL expected {expected}, got {got}: {tool} {given.get('command') or given.get('file_path') or given} (cwd {cwd})\n     {stderr}")
    print(f"{len(cases) - failures}/{len(cases)} cases pass")
    sys.exit(1 if failures else 0)
