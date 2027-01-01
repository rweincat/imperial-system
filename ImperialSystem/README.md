<div align="center">

# 👑 ImperialSystem

**러시아 제국 군주제 · 신분제 기반 Minecraft Paper 플러그인 & 내장 Discord 봇**

별도의 Discord 봇 호스팅이나 DiscordSRV 같은 외부 플러그인 없이,  
마인크래프트 서버 안에서 계급 · 왕위 계승 · 위치 공개 · 인원 명부 · RGB 칭호를 통합 관리합니다.

![Java](https://img.shields.io/badge/Java-21-ED8B00?style=flat-square&logo=openjdk&logoColor=white)
![Paper](https://img.shields.io/badge/Paper-1.21.4-2B2D42?style=flat-square)
![JDA](https://img.shields.io/badge/JDA-6.8.0-5865F2?style=flat-square&logo=discord&logoColor=white)
![SQLite](https://img.shields.io/badge/Database-SQLite-003B57?style=flat-square&logo=sqlite&logoColor=white)
![Gradle](https://img.shields.io/badge/Build-Gradle%208.12-02303A?style=flat-square&logo=gradle&logoColor=white)

[주요 기능](#-주요-기능) · [빌드 방법](#-1단계-jar-파일-빌드하기) · [Discord 설정](#-2단계-discord-봇-생성-및-권한-설정) · [서버 적용](#-4단계-paper-서버-적용-및-configyml-설정) · [명령어](#-명령어-모음) · [문제 해결](#-문제-발생-시-빠른-체크리스트)

</div>

---

## ✨ 주요 기능

- **내장 Discord 봇 (JDA 6)**: 별도 봇 호스팅 없이 마인크래프트 서버 실행 시 함께 동작 (연결 실패 시 서버는 유지되고 자동 재연결)
- **간편 계정 연동 (코드 모드 전환 가능)**: 기본값은 접속 중인 미인증 계정을 `!마크 <닉네임>`으로 바로 연동 (오프라인 차단). `config.yml`에서 `verification.require-game-code: true`로 바꾸면 `/제국 인증` 6자리 일회용 코드 방식(솔트 SHA-256 해시, 실패 횟수 제한)으로 전환
- **4계급 신분제 & 정원 관리**: 차르(1) · 귀족(2) · 신민(무제한) · 농노(2), DB 트랜잭션으로 동시성/정원 초과 방지
- **수동 Discord 역할 부여 연동**:
  - 미연동 사용자에게 계급 역할을 직접 주면 즉시 회수
  - 인증된 사용자에게 **차르** 역할을 직접 주면 기존 차르 자동 해임(`신민` 전환) 후 교체 및 세대 번호 증가
  - 인증된 사용자에게 **귀족 / 농노** 역할을 직접 주면 정원 여유 시 승계, **정원 만석 시 새로 넣은 역할만 자동 회수**
- **자동 왕위 계승**:
  - 플레이어 처치(화살 등 투사체 소유자 포함) 시 처치자 즉위 (미연동이면 온라인 연동 인원 중 무작위)
  - 몬스터·낙사·용암·익사·폭발·공허·원인 불명(`불의의 사고`) 사망 시 `SecureRandom` 균등 확률 무작위 선출
  - 후보자가 없으면 왕위 공석 유지 → 이후 적격자 접속 시 자동 복구 (관리자 박탈 공석은 자동 선출 안 함)
  - 차르 역할 ID는 유지하고 이름만 `(1대)차르`, `(2대)차르`처럼 자동 변경
- **차르 위치 공개**: 접속 즉시 + 60분마다 Discord 공지 채널 및 **인게임 시스템 채팅 방송 + 차르 5초 발광** (차르 교체 시 타이머 자동 리셋)
- **RGB 머리 위 칭호 & TAB 리스트**: Discord 역할의 실제 HEX/RGB 색상을 읽어 머리 위 `TextDisplay` 2줄 칭호와 **TAB 리스트 `[역할명] 닉네임`**에 동시 표시 (타 플러그인 팀 비간섭, 퇴장·종료 시 즉시 복구)
- **인게임 `!` 명령어 지원**: 마인크래프트 채팅에서도 `!임명`, `!박탈`, `!초기화`, `!계급` 등 동일하게 사용 가능 (관리자 명령어는 OP / `imperial.admin`)
- **제국 인원 명부 (`#제국-인원명부`)**: `!리스트`로 채널 1회 자동 생성, 5분 주기 + 변동 즉시 Embed 수정 갱신 (멘션 알림 억제)
- **SQLite 영구 저장 & 자동 복구**: `data.db` 저장, Discord API 오류 시 `pending_actions` 큐에 기록 후 자동 재시도

---

## 🏛️ 4계급 구조

| 우선순위 | 계급 | 러시아어 | 정원 | Minecraft 효과 | 비고 |
| :---: | :---: | :---: | :---: | --- | --- |
| 1 | **차르** | Царь | 1명 | 행운 III · 신속 II · 성급함 II · 힘 I · 저항 I · 재생 I · 생명력 강화 III(+6하트) | 매시간/접속 즉시 위치 공개, 역할명 `(n대)차르` |
| 2 | **귀족** | Дворяне | 2명 | 행운 II · 신속 I · 성급함 I · 힘 I | 체력/회복/저항 없음, 정원 초과 시 거부 |
| 3 | **신민** | Подданные | 무제한 | 없음 | 인증 완료 기본 계급 (`!박탈 신민` 불가) |
| 4 | **농노** | Крепостные | 2명 | 구속 I · 채굴 피로 I | 정원 초과 시 임명/수동 부여 거부 |

---

## 📋 요구 사항

- **Java**: 21+
- **서버 코어**: Paper **1.21.4** (다른 버전 사용 시 `build.gradle`의 `paper-api` 버전을 서버 버전에 맞게 변경)
- **Gradle**: 8.x+ (GitHub Actions 자동 빌드 사용 시 로컬 설치 불필요)
- **Discord**: 봇 애플리케이션 + `SERVER MEMBERS INTENT` & `MESSAGE CONTENT INTENT` 활성화

---

## 🛠️ 1단계: JAR 파일 빌드하기

### 방법 A — 내 컴퓨터에서 직접 빌드 (가장 빠름)

```bash
git clone <YOUR_REPO_URL>
cd ImperialSystem
gradle shadowJar
```

빌드 완료 후 생성되는 파일:
```text
build/libs/ImperialSystem-1.0.0.jar
```

### 방법 B — GitHub Actions 자동 빌드

`ImperialSystem/` **안의 내용물**(`build.gradle`, `settings.gradle`, `src/`, `.github/` 등)을 GitHub 저장소 **루트(맨 위)**에 올리면 푸시할 때마다 자동으로 빌드됩니다.

1. GitHub 저장소 상단 **Actions** 탭 이동
2. 최신 **`Build ImperialSystem JAR`** 실행 클릭
3. 하단 **Artifacts**에서 **`ImperialSystem-jar`** 다운로드
4. 압축 해제 → `ImperialSystem-1.0.0.jar` 확인

> ⚠️ `ImperialSystem/`이 저장소의 하위 폴더로 들어가 있으면 GitHub Actions가 `.github/workflows/build.yml`을 자동 인식하지 못합니다. 자동 빌드를 쓰려면 `ImperialSystem/` 내부 파일을 저장소 루트에 올려 주세요.

---

## 🤖 2단계: Discord 봇 생성 및 권한 설정

1. [Discord Developer Portal](https://discord.com/developers/applications) 접속 → **New Application**으로 앱 생성
2. 왼쪽 **Bot** 탭 → **Reset Token**으로 **봇 토큰** 복사 및 별도 보관 *(외부 공개·GitHub 업로드 절대 금지)*
3. 같은 **Bot** 탭의 **Privileged Gateway Intents**에서 아래 두 항목을 **반드시 ON** → **Save Changes**
   - `SERVER MEMBERS INTENT`
   - `MESSAGE CONTENT INTENT`
4. 왼쪽 **OAuth2 → URL Generator** 이동
   - **SCOPES**: `bot` 체크
   - **BOT PERMISSIONS**: 아래 6개 체크
     - `View Channels`
     - `Send Messages`
     - `Embed Links`
     - `Read Message History`
     - `Manage Roles`
     - `Manage Channels`
5. 맨 아래 생성된 초대 URL로 본인 Discord 서버에 봇을 초대합니다.

---

## 🧩 3단계: Discord 서버 역할·채널 준비 및 ID 복사

1. Discord **설정(톱니바퀴) → 고급 → 개발자 모드 ON**
2. **서버 설정 → 역할**에서 4개 계급 역할을 생성합니다: `차르`, `귀족`, `신민`, `농노`
   - **역할 색상은 Discord에서 직접 설정하세요.** 플러그인은 색상을 변경하지 않고 그대로 마인크래프트 머리 위 RGB 칭호(`TextDisplay`)에 반영합니다.
   - **중요**: 역할 목록에서 **봇의 역할을 위 4개 계급 역할보다 위**로 드래그해 배치하세요.
3. 텍스트 채널 **2개**를 생성합니다.
   - 공지 채널 (예: `#제국-공지`)
   - 왕위 계승 채널 (예: `#왕위-계승`)
   - *(`#제국-인원명부` 채널은 `!리스트` 실행 시 자동 생성되므로 직접 만들 필요 없습니다.)*
4. 아래 **7개 ID**를 각각 우클릭 → **ID 복사**로 메모해 둡니다.
   - 서버(Guild) ID 1개
   - 공지 채널 ID, 왕위 계승 채널 ID (2개)
   - 차르, 귀족, 신민, 농노 역할 ID (4개)

---

## 🚀 4단계: Paper 서버 적용 및 `config.yml` 설정

1. Paper 서버의 `plugins/` 폴더에 `ImperialSystem-1.0.0.jar`를 넣습니다.
2. 서버를 **1회 실행 후 종료**하면 `plugins/ImperialSystem/config.yml`과 `data.db`가 자동 생성됩니다.
3. `plugins/ImperialSystem/config.yml`을 열어 2·3단계에서 복사한 값을 입력합니다.

```yaml
discord:
  enabled: true
  token: "2단계에서_복사한_봇_토큰"
  guild-id: "서버_ID"

  channels:
    announcements: "공지_채널_ID"
    succession: "왕위_계승_채널_ID"

  roles:
    tsar: "차르_역할_ID"
    noble: "귀족_역할_ID"
    subject: "신민_역할_ID"
    serf: "농노_역할_ID"
```

4. 서버를 다시 시작하고 콘솔에 아래 두 메시지가 출력되는지 확인합니다.
   ```text
   [Discord] 봇 로그인 완료.
   [ImperialSystem] 정상 활성화되었습니다.
   ```

> 상세 설정 문서는 [`docs/SETUP.md`](./docs/SETUP.md), 전체 기획서 및 설계 결정 기록은 [`SPEC.md`](./SPEC.md)에서 확인할 수 있습니다.

---

## ✅ 5단계: 최초 연동 및 기본 세팅

1. **계정 인증 (모든 플레이어 필수)**
   - 플레이어가 마인크래프트 서버에 접속한 상태로 Discord에서 `!마크 <마인크래프트닉네임>` 입력
   - 오프라인이거나 접속 중이 아니면 연동되지 않으며, 완료 즉시 **신민** 계급·Discord 역할·머리 위 RGB `TextDisplay` 칭호가 적용됩니다.
   - *(보안이 필요하면 `config.yml`에서 `verification.require-game-code: true`로 설정해 `/제국 인증` → `!마크 <닉네임> <6자리코드>` 방식을 사용할 수 있습니다.)*
2. **제1대 차르 임명 (Discord 관리자)**
   - `!임명 차르 @사용자` *(또는 인증된 사용자에게 차르 역할을 직접 부여해도 자동 해임·교체됩니다)*
   - 역할 이름이 `(1대)차르`로 변경되고, 차르가 접속 중이면 즉시 위치 보고가 게시됩니다.
3. **인원 명부 생성 (Discord 관리자)**
   - `!리스트` 실행 → `#제국-인원명부` 채널 및 Embed 자동 생성 (5분 주기 + 변동 즉시 갱신)

---

## 📜 명령어 모음

### Minecraft 명령어

| 명령어 | 설명 |
| --- | --- |
| `/제국 인증` | Discord 계정 연동용 6자리 일회용 코드 발급 (5분 유효, 1회용) |
| `/제국 정보` | 본인의 인증 상태 및 현재 계급 조회 |

### Discord 명령어

| 명령어 | 권한 | 설명 |
| --- | :---: | --- |
| `!마크 <닉네임>` | 일반/관리자 | 접속 중인 미인증 계정 즉시 연동 / 이미 인증된 계정은 상태 조회 *(일반 사용자는 본인 정보만 상세 조회)* |
| `!마크 <닉네임> <인증코드>` | 일반 | 코드 모드(`require-game-code: true`) 사용 시 연동 |
| `!계급 @사용자` | 일반 | 대상 사용자의 계급 조회 |
| `!계급목록` | 일반 | 계급별 인원 현황 및 정원 조회 |
| `!왕실` | 일반 | 현재 차르 및 귀족 현황 조회 |
| `!왕위공석` | 일반 | 왕위 공석 여부 및 사유 확인 |
| `!연대기` | 일반 | 최근 왕위 계승 연대기(최대 10건) 조회 |
| `!임명` | 관리자 | 기존 차르를 제외하고 인증된 인원 중 1명을 무작위로 차르 임명 |
| `!임명 <귀족\|신민\|농노> @사용자` | 차르/관리자 | 대상 사용자에게 계급 임명 *(차르 임명은 관리자 전용)* |
| `!박탈 <귀족\|농노> @사용자` | 차르/관리자 | 대상 사용자의 계급 박탈 *(차르 박탈은 관리자 전용, 신민 박탈 불가)* |
| `!리스트` | 관리자 | `#제국-인원명부` 채널 생성 및 즉시 갱신 |
| `!역할점검` | 관리자 | Discord 역할 ID·권한·봇 역할 위치 점검 |
| `!초기화` | 관리자 | 차르 대수 초기화 및 인증된 모든 인원을 `신민`으로 변경 |
| `!도움말` | 일반 | 전체 명령어 안내 |

---

## 🩺 문제 발생 시 빠른 체크리스트

| 증상 | 확인 사항 |
| --- | --- |
| 봇이 `!` 명령어에 반응하지 않음 | Developer Portal의 `MESSAGE CONTENT INTENT` ON 여부, `config.yml`의 `guild-id` 확인 |
| 역할 부여·`(n대)차르` 이름 변경 실패 | 봇의 `Manage Roles` 권한 및 **봇 역할 위치가 4개 계급 역할보다 위**인지 확인 |
| `!리스트`로 채널이 생성되지 않음 | 봇의 `Manage Channels` 권한 확인 |
| 귀족/농노 역할을 수동으로 줬는데 바로 빠짐 | 정원(기본 2명) 만석 또는 대상자의 `!마크 <닉네임>` 인증 미완료 상태 |
| 머리 위 RGB 칭호가 보이지 않음 | 인증 완료된 플레이어에게만 표시되며 `nametag.enabled` / `use-rgb-text-display`가 `true`인지 확인 |
| 다른 Paper 버전을 사용 중임 | `build.gradle`의 `paper-api` 버전을 서버 버전에 맞춰 변경 후 재빌드 |

---

## 📁 프로젝트 구조

```text
ImperialSystem/
├── .github/workflows/
│   └── build.yml           # GitHub Actions 자동 JAR 빌드
├── docs/
│   └── SETUP.md            # 상세 설치 및 Discord 설정 가이드
├── SPEC.md                 # 기준 개발 명세서 및 설계 결정 기록
├── README.md               # 프로젝트 안내 · 빌드 · 설치 · 사용법
├── .gitignore              # 토큰/DB/빌드 산출물 커밋 방지
├── build.gradle
├── settings.gradle
└── src/main/
    ├── java/pet/imperial/system/
    │   ├── ImperialSystem.java
    │   ├── config/
    │   ├── database/
    │   ├── discord/
    │   ├── history/
    │   ├── location/
    │   ├── nametag/
    │   ├── ranks/
    │   ├── succession/
    │   ├── sync/
    │   ├── util/
    │   └── verification/
    └── resources/
        ├── plugin.yml
        └── config.yml      # 기본 템플릿 (플레이스홀더만 포함)
```

---

## 🔒 보안 주의 사항

- 실제 Bot 토큰이 입력된 서버의 `plugins/ImperialSystem/config.yml`과 `data.db`는 **절대 GitHub에 커밋하지 마세요.**
- `.gitignore`에 `*.db`, `*.jar`, `plugins/`, 루트 `config.yml`, `.env`가 기본 제외되어 있습니다.
- 인증 코드는 DB에 솔트 SHA-256 해시로만 저장되며 원문과 봇 토큰은 콘솔 로그에 출력되지 않습니다.

---

## 📄 라이선스

원하는 라이선스(예: MIT)를 선택해 `LICENSE` 파일을 추가하세요.
