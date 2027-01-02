<div align="center">

# ImperialSystem

**Minecraft Paper 1.21.4 plugin with an embedded Discord bot for imperial ranks, throne succession, location broadcasts, and RGB nametags**

The plugin project lives in [`./ImperialSystem/`](./ImperialSystem/).  
See **[`ImperialSystem/README.md`](./ImperialSystem/README.md)** for full build, Discord setup, commands, language switching, and troubleshooting docs.

![Java](https://img.shields.io/badge/Java-21-ED8B00?style=flat-square&logo=openjdk&logoColor=white)
![Paper](https://img.shields.io/badge/Paper-1.21.4-2B2D42?style=flat-square)
![JDA](https://img.shields.io/badge/JDA-6.8.0-5865F2?style=flat-square&logo=discord&logoColor=white)
![SQLite](https://img.shields.io/badge/Database-SQLite-003B57?style=flat-square&logo=sqlite&logoColor=white)

</div>

---

## Quick Start

1. **Build the JAR**
   ```bash
   cd ImperialSystem
   gradle shadowJar
   # Output: ImperialSystem/build/libs/ImperialSystem-1.0.0.jar
   ```
   > For GitHub Actions builds, push the **contents** of `ImperialSystem/` to your repository root.

2. **Configure the Discord Bot**
   - Create a bot in the [Discord Developer Portal](https://discord.com/developers/applications) and copy its token.
   - Enable `SERVER MEMBERS INTENT` and `MESSAGE CONTENT INTENT`.
   - Permissions: `View Channels`, `Send Messages`, `Embed Links`, `Read Message History`, `Manage Roles`, `Manage Channels`.
   - Position the bot role **above** the 4 rank roles (`Tsar`, `Noble`, `Subject`, `Serf`).

3. **Install on Paper**
   - Put `ImperialSystem-1.0.0.jar` in `plugins/`, start and stop once.
   - Fill in `plugins/ImperialSystem/config.yml` (token, guild ID, 2 channel IDs, 4 role IDs) and restart.

4. **Link & Switch Language**
   - Link while online in Discord: `!link <MinecraftName>` *(code mode: set `require-game-code: true`)*
   - Admin setup: `!appoint tsar @user`, `!list`
   - Language: Fresh installs default to **English (`en`)**; existing upgraded databases stay **Korean (`ko`)**. Switch anytime with `!language en` / `!language ko` (or `/imperial language en|ko`).

---

## Documentation

- **Full README**: [`ImperialSystem/README.md`](./ImperialSystem/README.md)
- **Setup Guide**: [`ImperialSystem/docs/SETUP.md`](./ImperialSystem/docs/SETUP.md)
- **Specification**: [`ImperialSystem/SPEC.md`](./ImperialSystem/SPEC.md)
