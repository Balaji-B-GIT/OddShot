# CLAUDE.md

@AGENTS.md

## Claude Code Specific Notes
- Your agent identifier in `.ai/` logs, handoffs, and commit trailers is **`[Claude Code]`** (e.g., `Agent: Claude Code`).
- **Start every session** by running `./.ai/sync.sh status` and reading `.ai/STATE.md` and `.ai/HANDOFF.md`.
- **Be honest about verification:** If Android SDK/Gradle is unavailable in your environment, state that clearly in `.ai/CHANGELOG_AI.md` and `.ai/HANDOFF.md` so Antigravity can build and verify the APK.
- **When doing an audit**, write findings directly into `.ai/HANDOFF.md` (with `Severity`, `file:line`, evidence, exact fix, and `Effort: S/M/L`) addressed to `[Antigravity]` / `[User]` so Antigravity can immediately review or implement them.
- **Do not duplicate rules here** — put shared project instructions in `AGENTS.md` and architectural choices in `.ai/DECISIONS.md`.
