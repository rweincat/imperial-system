# ImperialSystem

러시아 제국 군주제·신분제를 모티브로 한 **Minecraft Paper 플러그인 + 내장 Discord 봇** 통합 프로젝트입니다.  
별도의 Discord 봇 호스팅이나 DiscordSRV 같은 외부 플러그인 없이, 마인크래프트 서버 내부에서 계급, 왕위 계승, 위치 공개, 인원 명부, RGB 칭호를 통합 관리합니다.

> 상세 기획서 및 진행 기록은 [`SPEC.md`](./SPEC.md)에서 확인할 수 있습니다.

---

## 주요 기능

- **내장 Discord 봇 (JDA 6)**: 별도 호스팅 없이 플러그인과 함께 자동 실행
- **안전한 계정 연동**: 게임 내 `/제국 인증` 일회용 6자리 코드(5분 만료, SHA-256 해시 저장) ↔ Discord `!마크`
- **4계급 신분제**: 차르(1명) · 귀족(2명) · 신민(무제한) · 농노(2명) 정원 관리 및 버프/디버프 자동 적용
- **자동 왕위 계승**:
  - 플레이어 처치(투사체 포함) 시 처치자 즉위 (미연동 시 온라인 연동 인원 중 무작위)
  - 비플레이어 사망(몬스터, 환경, 원인 불명) 시 `SecureRandom` 무작위 선출
  - 세대 번호(`(n대)차르`) 자동 증가 및 연대기 영구 기록
- **차르 위치 공개**: 접속 즉시 + 60분마다 공지 채널에 좌표/차원 보고
- **RGB 칭호 동기화**: Discord 역할 색상을 그대로 읽어 `TextDisplay` 머리 위 칭호에 반영
- **제국 인원 명부**: `!리스트`로 `제국-인원명부` 채널 자동 생성, 5분 주기 및 변경 즉시 Embed 갱신
- **SQLite 영구 저장 & 복구**: `data.db` 기준 영구 저장, Discord API 오류 시 자동 재시도
- **수동 Discord 역할 부여 연동**: 인증된 사용자에게 차르 역할을 직접 주면 기존 차르가 자동 해임·교체되고, 귀족/농노는 정원 초과 시 추가된 역할이 자동 회수됩니다(미연동자는 즉시 회수).

---

## 요구 사항

- **Java**: 21+
- **서버 코어**: Paper 1.21.4 (호환 1.21.x 계열은 빌드 버전 조정 가능)
- **Gradle**: 8.x+
- **Discord**: 봇 애플리케이션 + Message Content Intent & Server Members Intent 활성화

---

## 빌드 방법

### 방법 1: 로컬 빌드
```bash
git clone <YOUR_REPO_URL>
cd ImperialSystem
gradle shadowJar
```

빌드 산출물: `build/libs/ImperialSystem-1.0.0.jar`

### 방법 2: GitHub Actions 자동 빌드
이 저장소를 GitHub에 푸시하면 `.github/workflows/build.yml`이 자동으로 Java 21 + Gradle 8.12로 빌드하여 **Actions → Artifacts**에서 `ImperialSystem-1.0.0.jar`를 내려받을 수 있습니다.

---

## 설치 및 Discord 봇 설정

상세 설정 단계(개발자 모드, ID 확인, 역할 순서, 최초 연동)는 [`docs/SETUP.md`](./docs/SETUP.md)에 정리되어 있습니다.

1. **Discord Developer Portal**에서 봇을 생성하고 토큰을 발급받습니다.
2. **Bot → Privileged Gateway Intents**에서 아래 두 항목을 반드시 **ON**으로 설정합니다.
   - `SERVER MEMBERS INTENT`
   - `MESSAGE CONTENT INTENT`
3. 봇 초대 시 아래 권한을 부여합니다.
   - `View Channels`, `Send Messages`, `Embed Links`, `Read Message History`, `Manage Roles`, `Manage Channels`
4. Discord 서버에서 **봇의 역할 위치**를 차르/귀족/신민/농노 역할보다 **위에** 배치합니다.
5. `build/libs/ImperialSystem-1.0.0.jar`를 서버의 `plugins/` 폴더에 넣고 서버를 1회 실행해 `plugins/ImperialSystem/config.yml`을 생성합니다.
6. `config.yml`에 아래 항목을 입력합니다.
   - `discord.token`: 봇 토큰 (**절대 GitHub에 커밋하지 마세요!**)
   - `discord.guild-id`: Discord 서버 ID
   - `discord.channels.announcements`: 공지 채널 ID
   - `discord.channels.succession`: 왕위 계승 채널 ID
   - `discord.roles.tsar` / `noble` / `subject` / `serf`: 각 계급 역할 ID
7. 서버를 재시작합니다.
   - 각 계급의 **색상은 Discord 역할 색상**으로 직접 설정하세요. 플러그인은 색상을 변경하지 않습니다.
   - `제국-인원명부` 채널은 Discord에서 `!리스트`를 실행하면 자동 생성됩니다.

---

## 명령어

### Minecraft 명령어
| 명령어 | 설명 |
| --- | --- |
| `/제국 인증` | Discord 계정 연동용 일회용 6자리 인증 코드 발급 (5분 유효) |
| `/제국 정보` | 자신의 인증 상태 및 계급 조회 |

### Discord 명령어
| 명령어 | 권한 | 설명 |
| --- | :---: | --- |
| `!마크 <닉네임> <인증코드>` | 일반 | Minecraft 계정과 Discord 계정 최초 연동 |
| `!마크 <닉네임>` | 일반/관리자 | 인증 상태 및 계급 조회 (일반 사용자는 본인 정보만 상세 조회) |
| `!계급 @사용자` | 일반 | 대상 사용자의 계급 조회 |
| `!계급목록` | 일반 | 계급별 인원 현황 조회 |
| `!왕실` | 일반 | 현재 차르 및 귀족 현황 조회 |
| `!왕위공석` | 일반 | 현재 왕위 공석 여부 및 사유 확인 |
| `!연대기` | 일반 | 최근 왕위 계승 연대기 조회 |
| `!임명 <차르\|귀족\|신민\|농노> @사용자` | 관리자 | 대상 사용자에게 계급 임명 |
| `!박탈 <차르\|귀족\|신민\|농노> @사용자` | 관리자 | 대상 사용자의 계급 박탈 (신민 박탈 불가, 차르 박탈 시 공석) |
| `!리스트` | 관리자 | `제국-인원명부` 채널 생성 및 즉시 갱신 |

---

## 프로젝트 구조

```text
ImperialSystem/
├── .github/workflows/
│   └── build.yml           # GitHub Actions 자동 JAR 빌드
├── docs/
│   └── SETUP.md            # 상세 설치 및 Discord 설정 가이드
├── SPEC.md                 # 상세 개발 명세서 및 진행 기록
├── README.md               # GitHub 프로젝트 안내 및 사용법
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
        └── config.yml      # 기본 템플릿 (토큰 플레이스홀더만 포함)
```

---

## 보안 주의 사항

- 실제 Bot 토큰이 입력된 서버의 `plugins/ImperialSystem/config.yml` 및 `data.db`는 절대 Git 저장소에 올리지 마세요.
- `.gitignore`에 `*.db`, `*.jar`, `plugins/`, 루트 `config.yml`이 기본 제외되어 있습니다.

---

## 라이선스

원하는 라이선스(예: MIT)를 선택해 `LICENSE` 파일을 추가하세요.
