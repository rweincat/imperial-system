<div align="center">

# ImperialSystem

**Minecraft Paper 1.21.4 plugin with an embedded Discord bot for imperial ranks, throne succession, location broadcasts, and RGB nametags**

Manage ranks, automatic succession, live registry embeds, Discord role sync, and RGB overhead/TAB nametags directly inside your Paper server—no separate bot hosting or DiscordSRV required.

![Java](https://img.shields.io/badge/Java-21-ED8B00?style=flat-square&logo=openjdk&logoColor=white)
![Paper](https://img.shields.io/badge/Paper-1.21.4-2B2D42?style=flat-square)
![JDA](https://img.shields.io/badge/JDA-6.8.0-5865F2?style=flat-square&logo=discord&logoColor=white)
![SQLite](https://img.shields.io/badge/Database-SQLite-003B57?style=flat-square&logo=sqlite&logoColor=white)
![Gradle](https://img.shields.io/badge/Build-Gradle%208.12-02303A?style=flat-square&logo=gradle&logoColor=white)

[Features](#features) · [Language](#language-support) · [Build](#1-build-the-jar) · [Discord Setup](#2-create-and-configure-the-discord-bot) · [Server Install](#4-install-on-paper-and-edit-configyml) · [Commands](#commands) · [Troubleshooting](#troubleshooting)

</div>

---

## Features

- **Embedded Discord Bot (JDA 6)**: Runs directly inside Paper with automatic reconnect if Discord is temporarily unavailable.
- **Instant Account Linking (Optional Code Mode)**: By default (`verification.require-game-code: false`), online unverified players link immediately with `!link <username>`. Set `require-game-code: true` to require a 6-digit single-use code from `/imperial verify` (salted SHA-256 hash + lockout).
- **4-Tier Rank System with Capacity Enforcement**: Tsar (1), Noble (2), Subject (unlimited), Serf (2), guarded by SQLite transactions.
- **Manual Discord Role Sync**:
  - Manually adding a managed rank role to an unverified user immediately removes it.
  - Assigning **Tsar** replaces the previous Tsar (demoted to Subject) and increments the generation number.
  - Assigning **Noble / Serf** promotes when capacity is available, or reverts the added role when full.
- **Automatic Throne Succession**:
  - Player kills (including projectile owners) crown the killer immediately if verified; otherwise picks a random verified online player.
  - Non-player deaths (mobs, fall, lava, drowning, explosions, void, or unknown causes) select a random eligible online player using `SecureRandom`.
  - If no candidate is online, the throne becomes vacant and auto-fills when an eligible player joins (admin revocations stay vacant).
  - The Tsar Discord role keeps its ID and updates its name automatically (e.g., `(Gen 1) Tsar`, `(Gen 2) Tsar`).
- **Tsar Location Broadcasts**: Announces integer coordinates and dimension to Discord and in-game system chat on join and every 60 minutes, applying **5 seconds of Glowing** to the Tsar. Timer resets whenever the Tsar changes.
- **RGB Overhead Nametags & TAB List**: Reads the actual Discord role HEX/RGB colors for 2-line `TextDisplay` overhead tags and `[Rank] Username` TAB list names. Cleans up immediately on death, world change, quit, and shutdown so tags never float on corpses.
- **In-Game `!` Commands**: Players, the Tsar, and admins can run the same `!` commands in Minecraft chat.
- **Auto-Updated Registry (`#imperial-registry`)**: Created once with `!list`, then updated by editing the embed every 5 minutes and on every rank change (mentions suppressed).
- **SQLite Persistence & Retry Queue**: Stores all state in `data.db` and retries failed Discord API calls via `pending_actions`.

---

## Language Support

- **Fresh installs** default to **English (`en`)**.
- **Existing servers upgrading with an existing `data.db`** automatically migrate and stay in **Korean (`ko`)**.
- Administrators can switch languages anytime—Discord messages, embeds, rank titles, Tsar role name, Minecraft chat, overhead nametags, TAB list, and registry all update immediately:
  - Discord / in-game chat: `!language en` or `!language ko` (aliases: `!lang`, `!언어`)
  - Minecraft command / console: `/imperial language en` or `/imperial language ko`
- Both English and Korean command aliases work regardless of the active display language (e.g., `!link` / `!마크`, `!appoint` / `!임명`, `!list` / `!리스트`).

---

## Ranks

| Priority | Rank | Default Cap | Minecraft Effects | Notes |
| :---: | :---: | :---: | --- | --- |
| 1 | **Tsar** | 1 | Luck III · Speed II · Haste II · Strength I · Resistance I · Regeneration I · Health Boost III (+6 hearts) | Hourly/on-join location report + 5s Glowing; role name `(Gen n) Tsar` |
| 2 | **Noble** | 2 | Luck II · Speed I · Haste I · Strength I | No health boost, regen, or resistance |
| 3 | **Subject** | Unlimited | None | Default rank on verification (cannot be revoked) |
| 4 | **Serf** | 2 | Slowness I · Mining Fatigue I | Capped at 2 |

---

## Requirements

- **Java**: 21+
- **Server Core**: Paper **1.21.4** (update `paper-api` in `build.gradle` if running a different version)
- **Gradle**: 8.x+ (optional if building with GitHub Actions)
- **Discord**: Bot application with `SERVER MEMBERS INTENT` and `MESSAGE CONTENT INTENT` enabled

---

## 1. Build the JAR

### Option A — Local Build

```bash
git clone <YOUR_REPO_URL>
cd ImperialSystem
gradle shadowJar
```

Output file:
```text
build/libs/ImperialSystem-1.0.0.jar
```

### Option B — GitHub Actions

Push the **contents** of `ImperialSystem/` (`build.gradle`, `settings.gradle`, `src/`, `.github/`, etc.) to the **root** of your GitHub repository:

1. Open the **Actions** tab on GitHub.
2. Select the latest **`Build ImperialSystem JAR`** workflow run.
3. Download **`ImperialSystem-jar`** from **Artifacts**.
4. Extract it to find `ImperialSystem-1.0.0.jar`.

---

## 2. Create and Configure the Discord Bot

1. Go to the [Discord Developer Portal](https://discord.com/developers/applications) and click **New Application**.
2. Open the **Bot** tab, click **Reset Token**, and copy your bot token safely *(never commit or share it)*.
3. Under **Privileged Gateway Intents**, enable both:
   - `SERVER MEMBERS INTENT`
   - `MESSAGE CONTENT INTENT`
4. Open **OAuth2 → URL Generator**:
   - **Scopes**: `bot`
   - **Bot Permissions**: `View Channels`, `Send Messages`, `Embed Links`, `Read Message History`, `Manage Roles`, `Manage Channels`
5. Invite the bot to your Discord server using the generated URL.

---

## 3. Prepare Roles, Channels, and IDs

1. Enable **Developer Mode** in Discord (**Settings → Advanced → Developer Mode**).
2. Create 4 roles: `Tsar`, `Noble`, `Subject`, `Serf`.
   - Choose any role colors directly in Discord—the plugin syncs them to Minecraft nametags and TAB names without modifying them.
   - **Important**: Drag the **bot's role above all 4 rank roles** in the role list.
3. Create 2 text channels:
   - Announcements channel (e.g., `#imperial-announcements`)
   - Succession channel (e.g., `#imperial-succession`)
   - *(`#imperial-registry` is created automatically by `!list`.)*
4. Right-click and copy these **7 IDs**:
   - Guild (Server) ID
   - Announcements channel ID & Succession channel ID
   - Tsar, Noble, Subject, and Serf role IDs

---

## 4. Install on Paper and Edit `config.yml`

1. Place `ImperialSystem-1.0.0.jar` inside your Paper server's `plugins/` folder.
2. Start and stop the server once to generate `plugins/ImperialSystem/config.yml` and `data.db`.
3. Fill in your Discord values inside `plugins/ImperialSystem/config.yml`:

```yaml
discord:
  enabled: true
  token: "YOUR_BOT_TOKEN"
  guild-id: "YOUR_DISCORD_SERVER_ID"

  channels:
    announcements: "ANNOUNCEMENT_CHANNEL_ID"
    succession: "SUCCESSION_CHANNEL_ID"

  roles:
    tsar: "TSAR_ROLE_ID"
    noble: "NOBLE_ROLE_ID"
    subject: "SUBJECT_ROLE_ID"
    serf: "SERF_ROLE_ID"
```

4. Restart the server and look for:
   ```text
   [Discord] Bot connected and ready.
   [ImperialSystem] Enabled successfully.
   ```

See [`docs/SETUP.md`](./docs/SETUP.md) for detailed setup instructions and [`SPEC.md`](./SPEC.md) for architecture and design decisions.

---

## 5. Initial Setup

1. **Account Linking**: Join the Minecraft server and run `!link <MinecraftName>` in Discord. Offline players are blocked. *(For 6-digit code mode, set `verification.require-game-code: true` and use `/imperial verify` → `!link <MinecraftName> <code>`.)*
2. **Appoint the First Tsar (Admin)**: Run `!appoint tsar @user` (or `!appoint` for a random verified player).
3. **Create the Registry (Admin)**: Run `!list` to create and populate `#imperial-registry`.
4. **Optional Language Switch (Admin)**: Run `!language ko` or `!language en`.

---

## Commands

### Minecraft Commands

| Command | Aliases | Description |
| --- | --- | --- |
| `/imperial verify` | `/imp`, `/제국 인증` | Issue a 6-digit one-time verification code (when code mode is enabled) |
| `/imperial info` | `/제국 정보` | View your verification status and current rank |
| `/imperial language <en\|ko>` | `/imperial lang`, `/제국 언어` | Change server & Discord bot language (OP / `imperial.admin`) |

### Discord & In-Game Chat `!` Commands

| Command | Korean Alias | Permission | Description |
| --- | --- | :---: | --- |
| `!link <username>` | `!마크` | Everyone | Link online unverified account immediately, or view status |
| `!link <username> <code>` | `!마크` | Everyone | Link using a 6-digit code when `require-game-code: true` |
| `!rank [@user]` | `!계급` | Everyone | View rank (username in-game, `@mention` in Discord) |
| `!ranks` | `!계급목록` | Everyone | Show member counts and capacity per rank |
| `!royal` | `!왕실` | Everyone | Show the current Tsar and Nobles |
| `!vacancy` | `!왕위공석` | Everyone | Check whether the throne is occupied or vacant |
| `!history` | `!연대기` | Everyone | View recent succession history |
| `!appoint <noble\|subject\|serf> @user` | `!임명` | Tsar / Admin | Appoint a verified player to Noble, Subject, or Serf |
| `!revoke <noble\|serf> @user` | `!박탈` | Tsar / Admin | Revoke Noble or Serf (reverts to Subject) |
| `!appoint` | `!임명` | Admin | Randomly appoint a verified player as Tsar (excluding current Tsar) |
| `!appoint tsar @user` / `!revoke tsar @user` | `!임명` / `!박탈` | Admin | Appoint or revoke the Tsar |
| `!list` | `!리스트` | Admin | Create/refresh the registry channel |
| `!rolecheck` | `!역할점검` | Admin | Check Discord role IDs, permissions, and hierarchy |
| `!reset` | `!초기화` | Admin | Reset Tsar generation and set all verified players to Subject |
| `!language <en\|ko>` | `!언어` | Admin | Switch Discord and Minecraft language (`en` / `ko`) |
| `!help` | `!도움말` | Everyone | Show command help |

---

## Troubleshooting

| Issue | Check |
| --- | --- |
| Bot ignores `!` commands | Enable `MESSAGE CONTENT INTENT` in Developer Portal and verify `discord.guild-id` |
| Role assignment or Tsar rename fails | Grant `Manage Roles` and drag the **bot role above all 4 rank roles**; run `!rolecheck` |
| `!list` cannot create channel | Grant `Manage Channels` permission to the bot |
| Manual Noble/Serf role is removed immediately | Rank capacity is full (default 2) or user is not yet linked with `!link` |
| Overhead RGB nametag missing | Shown only to verified players; verify `nametag.enabled` and `use-rgb-text-display` are `true` |
| Using a different Paper version | Update `paper-api` in `build.gradle` and rebuild |

---

## Project Structure

```text
ImperialSystem/
├── .github/workflows/
│   └── build.yml           # GitHub Actions automated JAR build
├── docs/
│   └── SETUP.md            # Detailed setup guide
├── SPEC.md                 # Specification & Architecture Decision Records
├── README.md               # Project overview & documentation
├── .gitignore              # Excludes tokens, DBs, and build artifacts
├── build.gradle
├── settings.gradle
└── src/main/
    ├── java/pet/imperial/system/
    │   ├── ImperialSystem.java
    │   ├── config/
    │   ├── database/
    │   ├── discord/
    │   ├── history/
    │   ├── i18n/           # Language.java & I18n.java
    │   ├── location/
    │   ├── nametag/
    │   ├── ranks/
    │   ├── succession/
    │   ├── sync/
    │   ├── util/
    │   └── verification/
    └── resources/
        ├── plugin.yml
        └── config.yml      # Template with placeholders only
```

---

## Security Notes

- Never commit a live `plugins/ImperialSystem/config.yml` containing your bot token or `data.db`.
- `.gitignore` excludes `*.db`, `*.jar`, `plugins/`, root `config.yml`, and `.env`.
- Verification codes are stored solely as salted SHA-256 hashes; raw codes and tokens are never logged.

---

## License

Add a `LICENSE` file of your choice (e.g., MIT).
