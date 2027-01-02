# ImperialSystem Specification (SPEC)

> Reference engineering specification and Architecture Decision Records for **ImperialSystem** (Minecraft Paper Plugin + embedded Discord Bot).

---

## Phase Tracker

- [x] **Phase 0**: API compatibility verification (Paper 1.21.4 / Java 21 / JDA 6.8.0 / SQLite 3.55.0.0)
- [x] **Phase 1**: Specification (`SPEC.md`), `README.md`, `.gitignore`
- [x] **Phase 2**: Gradle project setup (`settings.gradle`, `build.gradle`, `plugin.yml`, `config.yml`)
- [x] **Phase 3**: Core & database layer (`ConfigManager`, `DatabaseManager`, repositories, models, utilities)
- [x] **Phase 4**: Rank system (`Rank`, `RankCapacityManager`, `RankEffectManager`, `RankManager`)
- [x] **Phase 5**: Verification, succession, location, nametags, history (`Verification*`, `Succession*`, `LocationReporter`, `Nametag*`, `RoleColorManager`, `ImperialHistoryManager`)
- [x] **Phase 6**: Discord bot & sync layer (`Discord*`, `ImperialChatCommandListener`, `SynchronizationManager`, `PendingActionManager`, `ImperialSystem`)
- [x] **Phase 7**: Static verification & hardening (shared transaction connections, snowflake validation, main-thread snapshots, dead `TextDisplay` cleanup)
- [x] **Phase 8**: Operational completeness (auto-reconnect loop, location timer reset on succession, `!history`, `!rolecheck`, `!reset`, Tsar permissions, TAB prefix, glowing broadcast, GitHub Actions build)
- [x] **Phase 9**: Full English localization & runtime i18n (`Language`, `I18n`, `!language en|ko`, `/imperial language en|ko`, fresh DB defaults to `en`, existing `data.db` auto-migrates to `ko`)

> **Environment Note**: `java`, `javac`, and `gradle` are unavailable in this build container, so `.jar` compilation and live Paper runtime testing must be performed locally or via GitHub Actions.

---

## Architecture Decision Records (ADR)

| Topic | Decision | Rationale |
| --- | --- | --- |
| **Paper API / Java** | `io.papermc.paper:paper-api:1.21.4-R0.1-SNAPSHOT` / Java 21 | Java 21 LTS with Adventure, `TextDisplay`, and `DamageSource` APIs |
| **Discord Library** | `net.dv8tion:JDA:6.8.0` (excluding `opus-java`) | Lightweight JDA 6 bot without unused voice natives |
| **Role Colors API** | `role.getColors().getPrimary()` & `RoleUpdateColorsEvent` | JDA 6 replacement for deprecated `Role.getColor()` |
| **SQLite Driver** | `org.xerial:sqlite-jdbc:3.55.0.0` | WAL mode, `busy_timeout`, `PreparedStatement`, atomic transactions |
| **Shadow JAR** | `com.gradleup.shadow` `8.3.6` | Maintained Shadow plugin with `mergeServiceFiles()` |
| **Runtime i18n** | `I18n` + `Language` persisted in `imperial_state.language` | Fresh installs default to `en`; existing upgraded DBs without the column migrate to `ko` |
| **Command Aliases** | Dual English + Korean `!` aliases and `/imperial` (`imp`, `제국`) | Seamless UX regardless of active server language |
| **Overhead Nametags & TAB** | `TextDisplay` passenger + isolated `imperial_hide_tag` team + `playerListName` | Full RGB HEX colors without touching third-party scoreboard teams; cleaned on death/world change/quit |
| **Verification Mode** | Default `require-game-code: false` (online instant `!link <username>`); toggleable to 6-digit code mode | Low-friction setup with optional salted SHA-256 code verification |
| **Tsar Role Rename** | Keep role ID, rename role to `(Gen n) Tsar` / `(n대)차르` | Preserves Discord role color, permissions, and mentions |
| **Registry Mentions** | `setAllowedMentions(Collections.emptyList())` | Prevents repeated notification pings on periodic embed edits |

---

## 1. Overview

- **Project**: `ImperialSystem`
- **Type**: Minecraft Paper plugin with embedded JDA 6 Discord bot
- **Stack**: Java 21, Paper API 1.21.4, JDA 6.8.0, SQLite, Gradle, Adventure API

---

## 2. Ranks & Effects

| Priority | Rank | Default Max | Minecraft Effects |
| :---: | :---: | :---: | --- |
| 1 | Tsar | 1 | `LUCK` (2), `SPEED` (1), `HASTE` (1), `STRENGTH` (0), `RESISTANCE` (0), `REGENERATION` (0), `HEALTH_BOOST` (2) |
| 2 | Noble | 2 | `LUCK` (1), `SPEED` (0), `HASTE` (0), `STRENGTH` (0) |
| 3 | Subject | Unlimited | None |
| 4 | Serf | 2 | `SLOWNESS` (0), `MINING_FATIGUE` (0) |

- Every verified player holds exactly one rank.
- Capacity limits are enforced inside SQLite transactions.
- Appointing a new Tsar demotes the previous Tsar to `succession.former-tsar-rank` (default `SUBJECT`).
- **Permissions**: Both the **Tsar** and **Admins/OP** may appoint/revoke `Noble`, `Subject`, and `Serf`. Admin-only commands: bare `!appoint` (random Tsar), `!appoint`/`!revoke tsar`, `!reset`, `!list`, `!rolecheck`, `!language`.

---

## 3. Succession Rules

- **Player kill** (including projectile owners): crowns the killer immediately if verified; otherwise chooses randomly from eligible online verified guild members.
- **Non-player death**: chooses uniformly at random via `SecureRandom` from eligible online verified guild members.
- **No candidate**: throne becomes vacant (`NO_CANDIDATE_AFTER_DEATH`) and auto-fills on next eligible join. Admin revocations (`ADMIN_REMOVAL`) stay vacant until manually appointed.
- Duplicate death events are deduplicated with a short-lived lock.

---

## 4. Database Schema (`data.db`)

- `players` (`uuid` PK, `minecraft_name`, `discord_id` UNIQUE, `rank`, `verified`, `first_join`, `last_join`, `updated_at`)
- `imperial_state` (`id` PK=1, `current_tsar_uuid`, `tsar_generation`, `throne_status`, `vacancy_reason`, `registry_channel_id`, `registry_message_id`, `last_location_report`, `language`)
  - Migration: if `imperial_state` already existed without `language`, `ALTER TABLE imperial_state ADD COLUMN language TEXT NOT NULL DEFAULT 'ko'`.
  - Fresh install: creates `language TEXT NOT NULL DEFAULT 'en'` and inserts `'en'`.
  - `!reset` preserves the selected `language`.
- `succession_history` (`history_id` PK AI, `generation`, `previous_tsar_uuid`, `new_tsar_uuid`, `death_cause`, `succession_method`, `killer_uuid`, `created_at`, `notes`)
- `verification_codes` (`uuid` PK, `code_hash`, `salt`, `expires_at`, `used_at`, `attempt_count`)
- `pending_actions` (`action_id` PK AI, `action_type`, `payload`, `status`, `retry_count`, `created_at`, `updated_at`)

---

## 5. Security & Reliability Checklist

- [x] All SQL uses `PreparedStatement` (no string concatenation)
- [x] Bot token and raw verification codes are never logged
- [x] DB and Discord API calls run off the Paper main thread
- [x] Failed Discord actions queue in `pending_actions` and retry periodically
- [x] Deleted registry channels/messages recreate automatically and update DB IDs
- [x] Orphaned and dead-player `TextDisplay` entities are removed immediately
- [x] Config IDs sanitized and validated before use
- [ ] Local/GitHub Actions build of `ImperialSystem-1.0.0.jar` and live Paper server verification
