import { Crown, Shield, ScrollText, Users, Terminal, CheckCircle2, AlertCircle, Globe } from 'lucide-react';

const MODULES = [
  { group: 'Docs & Build', files: ['SPEC.md', 'README.md', 'docs/SETUP.md', '.gitignore', 'build.gradle', 'settings.gradle', 'plugin.yml', 'config.yml'] },
  { group: 'Core & DB', files: ['ImperialSystem.java', 'ConfigManager.java', 'DatabaseManager.java', 'PlayerRepository.java', 'ImperialRepository.java', 'SuccessionRepository.java', 'VerificationRepository.java', 'PendingActionRepository.java'] },
  { group: 'i18n & Utilities', files: ['Language.java', 'I18n.java', 'MessageFormatter.java', 'TimeUtil.java'] },
  { group: 'Ranks & Succession', files: ['Rank.java', 'RankCapacityManager.java', 'RankEffectManager.java', 'RankManager.java', 'DeathCauseResolver.java', 'SuccessorSelector.java', 'SuccessionManager.java', 'SuccessionListener.java', 'ImperialHistoryManager.java'] },
  { group: 'Auth, Location & Tags', files: ['VerificationManager.java', 'VerificationCommand.java', 'LocationReporter.java', 'RoleColorManager.java', 'NametagManager.java'] },
  { group: 'Discord & Sync', files: ['DiscordManager.java', 'DiscordRoleManager.java', 'DiscordAnnouncementManager.java', 'DiscordRegistryManager.java', 'DiscordCommandHandler.java', 'ImperialChatCommandListener.java', 'PendingActionManager.java', 'SynchronizationManager.java'] },
];

const RANKS = [
  { name: 'Tsar', cap: '1', effect: 'Luck III · Speed II · Haste II · Strength I · Resistance I · Regen I · Health Boost III', color: 'border-amber-500/40 text-amber-300' },
  { name: 'Noble', cap: '2', effect: 'Luck II · Speed I · Haste I · Strength I', color: 'border-sky-400/40 text-sky-300' },
  { name: 'Subject', cap: 'Unlimited', effect: 'No effects', color: 'border-zinc-500/40 text-zinc-200' },
  { name: 'Serf', cap: '2', effect: 'Slowness I · Mining Fatigue I', color: 'border-rose-400/40 text-rose-300' },
];

export default function App() {
  return (
    <div className="min-h-screen bg-zinc-950 text-zinc-100">
      <div className="mx-auto max-w-5xl px-6 py-12">
        <header className="border-b border-zinc-800 pb-8">
          <div className="flex items-center gap-2.5 text-amber-400">
            <Crown className="h-7 w-7" />
            <h1 className="text-3xl font-semibold tracking-tight text-white">ImperialSystem</h1>
          </div>
          <p className="mt-2 max-w-2xl text-sm leading-relaxed text-zinc-400">
            Minecraft Paper 1.21.4 plugin with an embedded JDA 6 Discord bot for imperial ranks,
            automatic throne succession, Tsar location broadcasts, and RGB overhead/TAB nametags.
            Full Gradle sources and documentation live in <code className="text-amber-300">/ImperialSystem/</code>.
          </p>
          <div className="mt-5 flex flex-wrap gap-6 text-xs text-zinc-300">
            <span className="inline-flex items-center gap-1.5">
              <CheckCircle2 className="h-4 w-4 text-emerald-400" />
              Java 21 · Paper 1.21.4 · JDA 6.8.0 · SQLite
            </span>
            <span className="inline-flex items-center gap-1.5">
              <Globe className="h-4 w-4 text-sky-400" />
              English default · Existing DBs stay Korean · <code className="text-zinc-100">!language en|ko</code>
            </span>
            <span className="inline-flex items-center gap-1.5">
              <AlertCircle className="h-4 w-4 text-amber-400" />
              Build locally with <code className="text-zinc-100">gradle shadowJar</code>
            </span>
          </div>
        </header>

        <section className="mt-10">
          <h2 className="flex items-center gap-2 text-sm font-semibold text-zinc-200">
            <Shield className="h-4 w-4 text-amber-400" />
            4-Tier Rank Structure
          </h2>
          <div className="mt-4 grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
            {RANKS.map((rank) => (
              <div key={rank.name} className={`rounded-lg border bg-zinc-900/60 p-4 ${rank.color}`}>
                <div className="flex items-baseline justify-between">
                  <span className="text-base font-semibold text-white">{rank.name}</span>
                  <span className="text-xs opacity-75">Cap: {rank.cap}</span>
                </div>
                <p className="mt-2 text-xs leading-relaxed text-zinc-300">{rank.effect}</p>
              </div>
            ))}
          </div>
        </section>

        <section className="mt-10 grid gap-6 md:grid-cols-2">
          <div className="rounded-lg border border-zinc-800 bg-zinc-900/40 p-5">
            <h2 className="flex items-center gap-2 text-sm font-semibold text-zinc-200">
              <Terminal className="h-4 w-4 text-amber-400" />
              Build & Setup
            </h2>
            <pre className="mt-3 overflow-x-auto rounded bg-zinc-950 p-3 text-xs leading-relaxed text-zinc-300">
{`cd ImperialSystem
gradle shadowJar
# Output: build/libs/ImperialSystem-1.0.0.jar`}
            </pre>
            <p className="mt-3 text-xs leading-relaxed text-zinc-400">
              Enable <span className="text-zinc-200">Server Members Intent</span> and{' '}
              <span className="text-zinc-200">Message Content Intent</span> in the Discord Developer Portal,
              then configure <code className="text-zinc-200">plugins/ImperialSystem/config.yml</code> with your token, guild ID, channel IDs, and role IDs.
            </p>
          </div>

          <div className="rounded-lg border border-zinc-800 bg-zinc-900/40 p-5">
            <h2 className="flex items-center gap-2 text-sm font-semibold text-zinc-200">
              <Users className="h-4 w-4 text-amber-400" />
              Key Commands
            </h2>
            <ul className="mt-3 space-y-1.5 text-xs text-zinc-300">
              <li><code className="text-amber-300">!link &lt;username&gt;</code> — Link online Minecraft account (or check status)</li>
              <li><code className="text-amber-300">!appoint / !revoke &lt;rank&gt; @user</code> — Manage ranks (Tsar / Admin)</li>
              <li><code className="text-amber-300">!appoint</code> — Randomly appoint a Tsar (Admin)</li>
              <li><code className="text-amber-300">!list / !rolecheck / !reset</code> — Registry, role check, reset (Admin)</li>
              <li><code className="text-amber-300">!language &lt;en|ko&gt;</code> — Switch Discord &amp; Minecraft language (Admin)</li>
              <li><code className="text-amber-300">!rank / !ranks / !royal / !vacancy / !history</code> — Status queries</li>
            </ul>
          </div>
        </section>

        <section className="mt-10">
          <h2 className="flex items-center gap-2 text-sm font-semibold text-zinc-200">
            <ScrollText className="h-4 w-4 text-amber-400" />
            Project Files (/ImperialSystem/)
          </h2>
          <div className="mt-4 grid gap-4 md:grid-cols-2 lg:grid-cols-3">
            {MODULES.map((m) => (
              <div key={m.group} className="rounded-lg border border-zinc-800 bg-zinc-900/40 p-4">
                <h3 className="text-xs font-semibold text-amber-300">{m.group}</h3>
                <ul className="mt-2 space-y-1 text-xs text-zinc-400">
                  {m.files.map((file) => (
                    <li key={file} className="truncate font-mono">{file}</li>
                  ))}
                </ul>
              </div>
            ))}
          </div>
        </section>
      </div>
    </div>
  );
}
