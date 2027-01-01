# ImperialSystem 개발 명세서 (SPEC)

> 본 문서는 **ImperialSystem (Minecraft Paper Plugin + 내장 Discord Bot)**의 기준 개발 명세서이자 진행 추적 문서입니다.  
> 실제 구현 과정의 기술적 결정 사항 및 변경 이력은 아래 **진행 상태** 및 **설계 결정 기록(ADR)** 섹션에 능동적으로 반영합니다.

---

## 진행 상태 (Phase Tracker)

- [x] **Phase 0**: 개발 환경 확인 및 최신 API 호환성 검증 (Paper 1.21.4 / Java 21 / JDA 6.8.0 / SQLite 3.55.0.0)
- [x] **Phase 1**: 기준 명세서(`SPEC.md`), GitHub용 `README.md`, `.gitignore` 작성
- [x] **Phase 2**: Gradle 프로젝트 구성 (`settings.gradle`, `build.gradle`, `plugin.yml`, `config.yml`)
- [x] **Phase 3**: 핵심 기반 모듈 (`ConfigManager`, `DatabaseManager`, Repository 계층, 모델, 유틸리티)
- [x] **Phase 4**: 계급 시스템 (`Rank`, `RankCapacityManager`, `RankEffectManager`, `RankManager`)
- [x] **Phase 5**: 인증·계승·위치·칭호·연대기 모듈 (`Verification*`, `Succession*`, `LocationReporter`, `Nametag*`, `RoleColorManager`, `ImperialHistoryManager`)
- [x] **Phase 6**: Discord 봇 및 동기화 모듈 (`Discord*`, `SynchronizationManager`, `PendingActionManager`, `ImperialSystem` 메인 클래스)
- [x] **Phase 7**: 정적 코드 검증 완료 (트랜잭션 내 커넥션 재사용, Snowflake 검증 가드, 메인 스레드 안전 스냅샷 보완) — *로컬 `gradle shadowJar` 빌드 및 Paper 실서버 테스트 대기*
- [x] **Phase 8**: 운영 완성도 보강 — Discord 자동 재연결 루프, 차르 교체 시 60분 위치 보고 타이머 리셋, 공석/전임 차르 공지 상세화, `!연대기` 명령어, `docs/SETUP.md`, GitHub Actions 자동 빌드(`.github/workflows/build.yml`) 추가 (Java 36파일 정적 검사 오류 0건)

> **환경 참고**: 현재 작업 컨테이너에는 `java`, `javac`, `gradle`이 설치되어 있지 않아 `.jar` 직접 컴파일 및 Paper 서버 실구동 테스트는 수행할 수 없습니다. 모든 소스 코드는 로컬 Java 21 + Gradle 환경에서 즉시 빌드할 수 있도록 공식 Paper 1.21.4 / JDA 6.8.0 API 시그니처 기준으로 작성합니다.

---

## 설계 결정 기록 (ADR)

| 항목 | 결정 내용 | 사유 |
| --- | --- | --- |
| **Paper API / Java** | `io.papermc.paper:paper-api:1.21.4-R0.1-SNAPSHOT` / Java 21 | Java 21 LTS 표준 및 Adventure/TextDisplay/DamageSource API 완벽 지원 |
| **Discord 라이브러리** | `net.dv8tion:JDA:6.8.0` (`opus-java` 제외) | JDA 6 계열 표준 사용, 음성 네이티브 제외로 JAR 용량 경량화 |
| **역할 색상 API** | `role.getColors().getPrimary()` 및 `RoleUpdateColorsEvent` | JDA 6에서 `Role.getColor()`가 deprecated되고 `RoleColors`로 전환됨 |
| **SQLite 드라이버** | `org.xerial:sqlite-jdbc:3.55.0.0` | WAL 모드 + `busy_timeout` + `PreparedStatement` + 트랜잭션으로 동시성/무결성 확보 |
| **Shadow JAR** | `com.gradleup.shadow` `8.3.6` | 구 `johnrengelman.shadow` 대체, `mergeServiceFiles()` 적용으로 SQLite 네이티브/서비스 보호 |
| **config.yml Git 정책** | `src/main/resources/config.yml`에는 플레이스홀더 템플릿만 유지, 실제 서버용 `config.yml`·`*.db`·`*.jar`는 `.gitignore`로 차단 | Paper `saveDefaultConfig()` 정상 동작과 토큰 유출 방지 동시 충족 |
| **TextDisplay 네임태그** | `Player` 탑승(`addPassenger`) + `org.bukkit.util.Transformation` + Scoreboard Team `NAME_TAG_VISIBILITY=NEVER` | 임의 RGB(HEX) 100% 표현, 기존 플러그인 팀 비파괴, 퇴장/종료 시 엔티티 즉시 제거 |
| **이름표 충돌 방지** | 전용 팀 이름(`imperial_hide_tag`)만 생성·관리하며 타 플러그인 팀은 절대 수정/삭제하지 않음 | 서버 내 타 플러그인과의 호환성 보장 |
| **사망 원인 판별** | `PlayerDeathEvent.getDamageSource()` + `EntityDamageByEntityEvent` 보조 판별 | 화살 등 투사체 소유자(ProjectileSource) 포함 실제 처치자 정확 추출 |
| **인증 방식** | 기본값 `verification.require-game-code: false`: 접속 중인 미인증 계정을 `!마크 <닉네임>`으로 즉시 연동 (오프라인 차단). `true`로 변경 시 `/제국 인증` 6자리 일회용 코드(SHA-256 솔트 해시, 실패 횟수 제한) 적용 | 사용자 편의 우선 기본값 제공, 필요 시 언제든 코드 기반 본인 확인 모드로 전환 가능 |
| **DB + 수동 역할 부여 규칙** | DB(`data.db`)가 기본 기준이되, Discord에서 **수동 역할 부여** 시 미연동자는 즉시 회수, 차르는 기존 차르 해임 후 교체, 귀족/농노는 정원 여유 시 승계·만석 시 즉시 회수. 역할 제거/서버 시작 시에는 DB 기준으로 복구 | 관리자 편의성과 정원·단일 군주 규칙 동시 보장 |
| **차르 역할 이름** | 역할 ID 유지, 이름만 `({n}대)차르`로 변경 (`Role.getManager().setName(...)`) | Discord 역할 색상 및 멘션/권한 참조 유지 |
| **인원 명부 멘션 억제** | `setAllowedMentions(Collections.emptyList())` 적용 | 명부 5분/즉시 갱신 시 반복 멘션 알림 방지 |

---

## 1. 프로젝트 개요

- **프로젝트명**: `ImperialSystem`
- **유형**: Minecraft Paper Plugin + 내장 Discord Bot
- **언어/기술**: Java 21, Paper API, JDA 6, SQLite, Gradle, Adventure API
- **콘셉트**: 러시아 제국 시대의 군주제와 신분제 기반 계급 및 왕위 계승 시스템

### 핵심 기능 (12개)
1. Discord 계정과 Minecraft 계정 연동 및 인증
2. Discord 역할과 Minecraft 계급 동기화
3. 차르, 귀족, 신민, 농노의 4계급 시스템
4. 계급별 Minecraft 특수 효과 적용
5. 차르 사망에 따른 자동 왕위 계승
6. 무작위 후계자 선정 (`SecureRandom`)
7. 차르의 세대 번호 및 역대 군주 기록
8. Discord 역할 색상(RGB/HEX)과 Minecraft 플레이어 이름/칭호 색상 동기화
9. 차르 위치 공개(접속 즉시 + 60분 주기)
10. Discord 제국 인원 명부(`제국-인원명부`) 자동 생성 및 갱신
11. 관리자용 Discord 명령어 (`!임명`, `!박탈`, `!리스트` 등)
12. SQLite(`data.db`) 기반 영구 데이터 저장, 복구 및 미완료 작업 재시도

외부 플러그인(DiscordSRV 등)에 의존하지 않는다.

---

## 2. 실행 생명주기

### 활성화 순서 (`onEnable`)
1. `config.yml` 로딩 및 검증
2. SQLite 데이터베이스 연결 및 스키마 초기화
3. 기존 플레이어 및 왕위 상태 데이터 로딩
4. Discord Bot 초기화 (실패해도 서버 다운 금지, 재연결 시도)
5. Discord 서버(Guild), 채널 및 4개 역할 ID 확인
6. 기존 Discord 역할과 데이터베이스 동기화
7. Bukkit 이벤트 리스너 및 `/제국` 명령어 등록
8. 정기 작업 등록 (매시간 위치 보고, 5분 명부 갱신, 만료 코드 정리, `pending_actions` 재시도)
9. 접속 중인 플레이어의 계급, 효과, TextDisplay 칭호 복구
10. 정상 작동 상태 전환

### 비활성화 순서 (`onDisable`)
1. 정기 작업 종료
2. 플러그인이 생성한 임시 `TextDisplay` 엔티티 제거
3. 임시 인증 코드 폐기/정리
4. Discord Bot 연결 정상 종료
5. 데이터베이스 변경사항 반영 및 연결 종료

---

## 3. Discord 설정 구조

- **서버(Guild) ID**: 1개
- **필수 입력 채널 ID (2개)**: 공지 채널(`announcements`), 왕위 계승 채널(`succession`)
- **자동 생성 채널**: `제국-인원명부` (`!리스트` 최초 실행 시 생성)
- **역할 ID (4개)**: `tsar`, `noble`, `subject`, `serf`
  - 차르 역할은 ID를 유지하며 이름만 `({n}대)차르`로 변경
  - 역할 색상은 Discord 관리자가 직접 설정 (플러그인은 색상을 변경하지 않음)
- **필수 권한**: View Channels, Send Messages, Embed Links, Read Message History, Manage Roles, Manage Channels
- **필수 Intent**: `GUILD_MESSAGES`, `GUILD_MEMBERS`, `MESSAGE_CONTENT`
- **관리자 명령어**: `Permission.ADMINISTRATOR` 보유자만 실행 가능

---

## 4. 계급 및 정원

| 우선순위 | 계급 | 러시아어 | 최대 인원 | Minecraft 효과 |
| :---: | :---: | :---: | :---: | --- |
| 1 | 차르 | Царь | 1명 | 행운 III (`LUCK`, 2), 신속 II (`SPEED`, 1), 성급함 II (`HASTE`, 1), 힘 I (`STRENGTH`, 0), 저항 I (`RESISTANCE`, 0), 재생 I (`REGENERATION`, 0), 생명력 강화 III (`HEALTH_BOOST`, 2) |
| 2 | 귀족 | Дворяне | 2명 | 행운 II (`LUCK`, 1), 신속 I (`SPEED`, 0), 성급함 I (`HASTE`, 0), 힘 I (`STRENGTH`, 0) |
| 3 | 신민 | Подданные | 무제한 | 없음 |
| 4 | 농노 | Крепостные | 2명 | 구속 I (`SLOWNESS`, 0), 채굴 피로 I (`MINING_FATIGUE`, 0) |

- 플레이어는 항상 **단 하나의 계급**만 보유한다.
- 귀족/농노 정원 초과 시 임명을 거부한다 (DB 트랜잭션 내 검사).
- 새 차르 임명 시 기존 차르는 자동으로 신민으로 전환된다.
- 동일 사용자를 차르로 재임명하는 경우 세대 번호를 증가시키지 않는다.
- 신민은 기본 계급이므로 `!박탈 신민`을 허용하지 않는다.
- 관리자에 의한 `!박탈 차르`는 왕위를 공석(`ADMIN_REMOVAL`)으로 만들며 자동 후계자 선출을 하지 않는다.

---

## 5. 계정 인증 정책

- 최초 접속 시 UUID 기준으로 레코드 생성 (미인증 상태, `discord_id = NULL`).
- 기본 모드(`verification.require-game-code: false`):
  - `!마크 <닉네임>`: 해당 플레이어가 **현재 서버에 접속 중이고 미인증 상태**이면 Discord ID ↔ Minecraft UUID를 즉시 1:1 연결하고 기본 계급 `신민`을 부여하며 명부를 즉시 갱신한다 (오프라인이면 거부).
  - 이미 인증된 계정 조회 시 일반 사용자는 본인 정보만 상세 조회 가능, 관리자는 타인 조회 가능.
  - 주의: 코드 없이 닉네임만으로 연동하므로 타인이 미인증 접속자의 닉네임을 먼저 선점할 위험이 있음.
- 코드 모드(`verification.require-game-code: true`):
  - `/제국 인증`: 6자리 숫자 코드 발급, 유효기간 5분, 1회 사용, UUID당 활성 코드 최대 1개(재발급 시 기존 코드 무효화), DB에는 해시만 저장, 원문 로그 금지.
  - `!마크 <닉네임> <인증코드>`: 코드 검증 후 1:1 연결 및 실패 횟수/재시도 제한 적용.

---

## 6. 왕위 계승 시스템

- **플레이어 처치** (화살 등 투사체 소유자 포함):
  - 처치자가 Discord 연동 완료 → 처치자 즉시 차르 즉위
  - 처치자가 미연동 → 적격 온라인 플레이어 중 `SecureRandom` 무작위 선출 (공지에 사유 명시)
- **비플레이어 사망** (몬스터, 낙사, 용암, 화재, 익사, 폭발, 공허, 굶주림, 마법, 환경, 원인 불명):
  - 원인 불명 시 `불의의 사고`로 표기
  - 계급 무관 온라인·연동·Discord 서버 소속·사망자 제외 후보 중 동일 확률 `SecureRandom` 선출
- **후보자 없음**:
  - 왕위 공석(`NO_CANDIDATE_AFTER_DEATH`), 기존 차르는 신민 전환
  - 이후 인증된 플레이어 접속 시 공석 사유가 `NO_CANDIDATE_AFTER_DEATH`일 때만 자동 선출 실행
- **중복 방지**: 동일 사망 이벤트 중복 처리 차단 및 DB 트랜잭션 처리

---

## 7. 위치 공개, 네임태그, 인원 명부

- **위치 공개**: 차르 접속 즉시 + 온라인 동안 60분마다 Discord 공지 채널 및 인게임 시스템 채팅에 정수 X/Y/Z 및 차원(`오버월드`, `네더`, `엔드`, 커스텀 월드명) 보고, 보고 시 차르에게 5초(100틱) 발광 효과 부여.
- **RGB 네임태그 & TAB**: Discord 역할의 `RoleColors.getPrimary()` HEX 색상을 Adventure `Component`에 적용하여 머리 위 2줄(`칭호\n닉네임`) `TextDisplay`와 TAB 리스트 `[역할명] 닉네임`에 동시 표시. 역할 색상 변경 이벤트(`RoleUpdateColorsEvent`) 및 주기 재조회로 실시간 동기화. 실패 시 기본 흰색 + 경고 로그.
- **인원 명부(`!리스트`)**: `제국-인원명부` 채널 1회 자동 생성, 채널/메시지 ID DB 저장, Embed 수정 방식으로 5분 자동 갱신 및 계급 변동 즉시 갱신, 차르→귀족→신민→농노 순 + 닉네임 알파벳순 정렬, 오프라인 포함, 미인증 제외, 허용 멘션 비활성화.

---

## 8. Discord 전체 명령어

- 인증/조회: `!마크 <닉네임>` (코드 모드 시 `!마크 <닉네임> <인증코드>`)
- 관리(Administrator / OP): `!임명` (기존 차르 제외 인증 인원 중 무작위 차르 임명), `!임명 <차르|귀족|신민|농노> @사용자(또는 인게임 닉네임)`, `!박탈 <차르|귀족|신민|농노> @사용자(또는 인게임 닉네임)`, `!초기화`, `!리스트`, `!역할점검`
- 일반 조회: `!계급 @사용자`, `!계급목록`, `!왕실`, `!왕위공석`, `!연대기`, `!도움말`

---

## 9. 데이터베이스 스키마 (`data.db`)

- `players` (`uuid` PK, `minecraft_name`, `discord_id` UNIQUE, `rank`, `verified`, `first_join`, `last_join`, `updated_at`)
- `imperial_state` (`id` PK=1, `current_tsar_uuid`, `tsar_generation`, `throne_status`, `vacancy_reason`, `registry_channel_id`, `registry_message_id`, `last_location_report`)
- `succession_history` (`history_id` PK AI, `generation`, `previous_tsar_uuid`, `new_tsar_uuid`, `death_cause`, `succession_method`, `killer_uuid`, `created_at`, `notes`)
- `verification_codes` (`uuid` PK, `code_hash`, `salt`, `expires_at`, `used_at`, `attempt_count`)
- `pending_actions` (`action_id` PK AI, `action_type`, `payload`, `status`, `retry_count`, `created_at`, `updated_at`)

---

## 10. 보안·성능·오류 복구 체크리스트

- [x] SQL 전체 `PreparedStatement` 사용 (문자열 연결 금지)
- [x] Bot 토큰 및 인증 코드 원문 로그 출력 금지
- [x] Paper 메인 스레드 내 DB/Discord 블로킹 호출 금지 (비동기 실행 후 Bukkit API는 메인 스레드 전환)
- [x] Discord API 오류 시 `pending_actions` 큐에 저장 후 주기 재시도
- [x] 명부 채널/메시지 삭제 감지 시 재생성 및 DB ID 갱신
- [x] `config.yml` 값 누락/형식 오류 검증 및 안전한 기본 동작 (Snowflake/플레이스홀더 가드 포함)
- [ ] 로컬 빌드 후 `ImperialSystem.jar` 생성 및 실서버 테스트 항목 검증
