import { Crown, Shield, ScrollText, Users, Terminal, CheckCircle2, AlertCircle } from 'lucide-react';

const MODULES = [
  { group: '문서 & 빌드', files: ['SPEC.md', 'README.md', '.gitignore', 'build.gradle', 'settings.gradle', 'plugin.yml', 'config.yml'] },
  { group: '핵심 & DB', files: ['ImperialSystem.java', 'ConfigManager.java', 'DatabaseManager.java', 'PlayerRepository.java', 'ImperialRepository.java', 'SuccessionRepository.java', 'VerificationRepository.java', 'PendingActionRepository.java'] },
  { group: '계급 & 계승', files: ['Rank.java', 'RankCapacityManager.java', 'RankEffectManager.java', 'RankManager.java', 'DeathCauseResolver.java', 'SuccessorSelector.java', 'SuccessionManager.java', 'SuccessionListener.java', 'ImperialHistoryManager.java'] },
  { group: '인증·위치·칭호', files: ['VerificationManager.java', 'VerificationCommand.java', 'LocationReporter.java', 'RoleColorManager.java', 'NametagManager.java'] },
  { group: 'Discord & 동기화', files: ['DiscordManager.java', 'DiscordRoleManager.java', 'DiscordAnnouncementManager.java', 'DiscordRegistryManager.java', 'DiscordCommandHandler.java', 'PendingActionManager.java', 'SynchronizationManager.java'] },
];

const RANKS = [
  { name: '차르', ru: 'Царь', cap: '1명', effect: '행운 II · 신속 II', color: 'border-amber-500/40 text-amber-300' },
  { name: '귀족', ru: 'Дворяне', cap: '2명', effect: '행운 I · 힘 I', color: 'border-sky-400/40 text-sky-300' },
  { name: '신민', ru: 'Подданные', cap: '무제한', effect: '특수 효과 없음', color: 'border-zinc-500/40 text-zinc-200' },
  { name: '농노', ru: 'Крепостные', cap: '2명', effect: '구속 I', color: 'border-rose-400/40 text-rose-300' },
];

export default function App() {
  return (
    <div className="min-h-screen bg-zinc-950 text-zinc-100">
      <div className="mx-auto max-w-5xl px-6 py-12">
        <header className="border-b border-zinc-800 pb-8">
          <div className="flex items-center gap-3 text-amber-400">
            <Crown className="h-7 w-7" />
            <span className="text-sm font-medium tracking-[0.2em] uppercase">Russian Imperial Empire</span>
          </div>
          <h1 className="mt-3 text-3xl font-semibold tracking-tight text-white">ImperialSystem</h1>
          <p className="mt-2 max-w-2xl text-sm leading-relaxed text-zinc-400">
            Minecraft Paper 1.21.4 플러그인과 JDA 6 내장 Discord 봇을 통합한 계급·왕위 계승·위치 공개·RGB 칭호 시스템 프로젝트입니다.
            전체 Gradle 소스와 문서는 <code className="text-amber-300">/ImperialSystem/</code> 경로에 생성되어 있습니다.
          </p>
          <div className="mt-5 flex flex-wrap gap-6 text-xs text-zinc-300">
            <span className="inline-flex items-center gap-1.5">
              <CheckCircle2 className="h-4 w-4 text-emerald-400" />
              Java 21 · Paper 1.21.4 · JDA 6.8.0 · SQLite
            </span>
            <span className="inline-flex items-center gap-1.5">
              <AlertCircle className="h-4 w-4 text-amber-400" />
              로컬 환경에서 <code className="text-zinc-100">gradle shadowJar</code> 빌드 필요
            </span>
          </div>
        </header>

        <section className="mt-10">
          <h2 className="flex items-center gap-2 text-sm font-semibold text-zinc-200">
            <Shield className="h-4 w-4 text-amber-400" />
            제국 4계급 구조
          </h2>
          <div className="mt-4 grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
            {RANKS.map((rank) => (
              <div key={rank.name} className={`rounded-lg border bg-zinc-900/60 p-4 ${rank.color}`}>
                <div className="flex items-baseline justify-between">
                  <span className="text-base font-semibold text-white">{rank.name}</span>
                  <span className="text-xs opacity-75">{rank.ru}</span>
                </div>
                <p className="mt-2 text-xs text-zinc-400">정원: {rank.cap}</p>
                <p className="mt-1 text-xs text-zinc-300">{rank.effect}</p>
              </div>
            ))}
          </div>
        </section>

        <section className="mt-10 grid gap-6 md:grid-cols-2">
          <div className="rounded-lg border border-zinc-800 bg-zinc-900/40 p-5">
            <h2 className="flex items-center gap-2 text-sm font-semibold text-zinc-200">
              <Terminal className="h-4 w-4 text-amber-400" />
              로컬 빌드 및 실행
            </h2>
            <pre className="mt-3 overflow-x-auto rounded bg-zinc-950 p-3 text-xs leading-relaxed text-zinc-300">
{`cd ImperialSystem
gradle shadowJar
# 산출물: build/libs/ImperialSystem-1.0.0.jar`}
            </pre>
            <p className="mt-3 text-xs leading-relaxed text-zinc-400">
              Discord Developer Portal에서 <span className="text-zinc-200">Server Members Intent</span>와{' '}
              <span className="text-zinc-200">Message Content Intent</span>를 켠 뒤, 서버의{' '}
              <code className="text-zinc-200">plugins/ImperialSystem/config.yml</code>에 토큰·서버 ID·채널 ID·역할 ID를 입력하세요.
            </p>
          </div>

          <div className="rounded-lg border border-zinc-800 bg-zinc-900/40 p-5">
            <h2 className="flex items-center gap-2 text-sm font-semibold text-zinc-200">
              <Users className="h-4 w-4 text-amber-400" />
              주요 명령어
            </h2>
            <ul className="mt-3 space-y-1.5 text-xs text-zinc-300">
              <li><code className="text-amber-300">/제국 인증</code> — 일회용 6자리 인증 코드 발급 (5분)</li>
              <li><code className="text-amber-300">!마크 &lt;닉네임&gt; &lt;코드&gt;</code> — Discord 계정 연동</li>
              <li><code className="text-amber-300">!임명 / !박탈 &lt;계급&gt; @사용자</code> — 계급 관리 (관리자)</li>
              <li><code className="text-amber-300">!리스트</code> — 제국-인원명부 채널 생성/갱신 (관리자)</li>
              <li><code className="text-amber-300">!계급 / !계급목록 / !왕실 / !왕위공석 / !연대기</code> — 현황 조회</li>
            </ul>
          </div>
        </section>

        <section className="mt-10">
          <h2 className="flex items-center gap-2 text-sm font-semibold text-zinc-200">
            <ScrollText className="h-4 w-4 text-amber-400" />
            생성된 프로젝트 파일 (/ImperialSystem/)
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
