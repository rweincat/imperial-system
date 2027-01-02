# ImperialSystem Setup Guide

## 1. Discord Developer Portal

1. Open the [Discord Developer Portal](https://discord.com/developers/applications) and create a **New Application**.
2. Go to the **Bot** tab, click **Reset Token**, and store the bot token safely.
3. Under **Privileged Gateway Intents**, enable both:
   - `SERVER MEMBERS INTENT`
   - `MESSAGE CONTENT INTENT`
4. Open **OAuth2 → URL Generator**, check the `bot` scope, and enable these permissions:
   - `View Channels`
   - `Send Messages`
   - `Embed Links`
   - `Read Message History`
   - `Manage Roles`
   - `Manage Channels`
5. Invite the bot to your Discord server using the generated URL.

---

## 2. Discord Server Roles and Channels

1. Enable **Developer Mode** in Discord (**Settings → Advanced**).
2. Create 4 roles: **Tsar**, **Noble**, **Subject**, **Serf**.
   - Pick any role colors in Discord—the plugin never overwrites them and mirrors them directly to Minecraft RGB nametags and TAB list names.
   - Move the **bot's role above all 4 rank roles** in **Server Settings → Roles**.
3. Create 2 text channels:
   - Announcements channel (e.g., `#imperial-announcements`)
   - Succession channel (e.g., `#imperial-succession`)
   - `#imperial-registry` is created automatically when you run `!list`.
4. Right-click and copy the Snowflake IDs for the server (guild), 2 channels, and 4 roles.

---

## 3. Server Install and `config.yml`

1. Place `ImperialSystem-1.0.0.jar` in your Paper server's `plugins/` folder.
2. Start and stop the server once to generate `plugins/ImperialSystem/config.yml` and `data.db`.
3. Edit `plugins/ImperialSystem/config.yml`:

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

4. Restart the server. Look for `[Discord] Bot connected and ready.` and `[ImperialSystem] Enabled successfully.` in the console.

> **Security**: Never commit a real `config.yml` containing your bot token or `data.db` to Git.

---

## 4. Language & First-Time Verification

- **Fresh installs** start in **English (`en`)**.
- **Existing servers upgrading with an existing `data.db`** automatically keep **Korean (`ko`)**.
- Switch anytime as an admin with `!language en` / `!language ko` (or `/imperial language en|ko`).
- Join the Minecraft server and run `!link <MinecraftName>` in Discord to link immediately as **Subject** *(or set `verification.require-game-code: true` and use `/imperial verify` → `!link <MinecraftName> <code>`)*.
- As a Discord administrator, run `!appoint tsar @user` (or `!appoint` for a random verified player) to crown the first Tsar.
- Run `!list` to create `#imperial-registry` and post the auto-updating member list.
