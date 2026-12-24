# Fork 分支与上游同步

本仓库是 [BeatsAD/quiet-tv](https://github.com/BeatsAD/quiet-tv) 的 fork，用于在保持上游可同步的前提下做本地二次开发。

## 约定

- `upstream` = https://github.com/BeatsAD/quiet-tv.git（只读上游）
- `origin` = https://github.com/bailang1/quiet-tv.git（本 fork）
- `main` 只镜像 `upstream/main`，不做本地改动；同步只做快进（`--ff-only`）。
- `feat/my` 是本地开发分支（跟踪 `origin/feat/my`），所有本地改动提交到这里。
- 需要单独任务分支时，从本地 `main` 拉出，完成后合入 `feat/my`；不长期维护。

## 同步上游

```bash
git fetch upstream
git checkout main
git merge --ff-only upstream/main
git push origin main
git checkout feat/my
git rebase main
git push --force-with-lease origin feat/my
```

不自动合并、不自动 rebase：同步前先看 `git log --oneline HEAD..upstream/main`，确认上游改动范围后再执行。
本 fork 的 `main` 只是上游镜像，推送 `origin main` 属正常同步，不受 AGENTS.md 里“不直接推送本地 main”的约束（该条针对上游项目）。

## 冲突与提交

- 冲突时优先采用上游实现，本地改动跟在其后；对上游文件的修改尽量小并集中成块。
- 本地新增文件（如 `.dsh/`、本文件）不参与上游冲突。
- 提交用中文 commit message，只暂存明确路径（不要 `git add .` / `git add -A`）。
- 不向 `upstream` 推送，不改写上游历史。

## 本地新增（DSH / AI 入口）

- `AGENTS.md` 末尾的「Fork 分支与上游同步」小节会被 AI 会话自动加载。
- `.dsh/skills/quiet-tv-switch/SKILL.md` 是 DSH 可发现的入口（`<项目根>/.dsh/skills/<name>/SKILL.md`），正文仍维护在原来的 `skills/quiet-tv-switch/SKILL.md`。
- `.agents/skills/` 也是 DSH 支持的目录（本仓库未使用）。
