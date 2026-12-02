# Instructions for AI contributors

Before changing anything in this repository, read `ROADMAP.md` in full.

`ROADMAP.md` is the project continuity document and records:
- the approved game canon and world names;
- non-negotiable design, tone, gameplay and architecture rules;
- current implementation status and known limitations;
- the ordered development roadmap and acceptance criteria.

Rules:
1. Do not silently redesign, rename, retheme, or replace the game.
2. Do not add a pre-Tower trial. The player starts directly on Eydar, floor one.
3. Preserve the single-player Android RPG direction and local-first architecture.
4. The deterministic game engine owns game state and outcomes; AI narrates and roleplays but cannot unilaterally mutate state.
5. Keep saves safe across app/content updates. Never ship destructive migrations without backup and tests.
6. Mark roadmap tasks complete only after implementation and verification. Use [~] for partial work.
7. After each meaningful change, update ROADMAP.md: status, version, limitations, and dated change log.
8. Check existing code and tests before assuming a feature exists. Never claim a placeholder is a finished system.
9. Keep secrets, private API keys, passwords, tokens and signing keys out of this public repository.
10. If a new user instruction conflicts with an older decision, follow the user's latest explicit decision and update ROADMAP.md so future work remains consistent.

When context is missing, treat ROADMAP.md plus the current repository as the project memory. If something is genuinely ambiguous and could change the game's identity or core rules, ask the owner before implementing it.
