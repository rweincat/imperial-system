# ImperialSystem 설치 및 설정 가이드

## 1. Discord Developer Portal 설정

1. [Discord Developer Portal](https://discord.com/developers/applications)에 접속하여 **New Application**을 생성합니다.
2. **Bot** 탭으로 이동해 **Reset Token**으로 봇 토큰을 발급받아 안전하게 보관합니다.
3. 같은 페이지의 **Privileged Gateway Intents**에서 아래 두 항목을 **반드시 ON**으로 저장합니다.
   - `SERVER MEMBERS INTENT`
   - `MESSAGE CONTENT INTENT`
4. **OAuth2 → URL Generator**에서 Scope로 `bot`을 선택하고, 아래 권한을 체크해 서버에 초대합니다.
   - `View Channels`
   - `Send Messages`
   - `Embed Links`
   - `Read Message History`
   - `Manage Roles`
   - `Manage Channels`

---

## 2. Discord 서버 역할 및 채널 준비

1. Discord 설정 → 고급에서 **개발자 모드**를 켭니다.
2. 4개 계급 역할을 생성합니다: **차르**, **귀족**, **신민**, **농노**.
   - 역할 색상은 Discord에서 직접 원하는 색상으로 설정하세요. (플러그인은 색상을 변경하지 않으며 그대로 마인크래프트 `TextDisplay`에 동기화합니다.)
   - **봇의 역할 위치**를 위 4개 계급 역할보다 **위**로 끌어올립니다.
3. 채널 2개를 준비합니다:
   - 공지 채널 (예: `#제국-공지`)
   - 왕위 계승 채널 (예: `#왕위-계승`)
   - `제국-인원명부` 채널은 `!리스트` 명령어 실행 시 자동 생성되므로 미리 만들지 않아도 됩니다.
4. 서버, 채널 2개, 역할 4개를 각각 우클릭 → **ID 복사**로 Snowflake ID를 기록합니다.

---

## 3. 서버 설치 및 `config.yml` 작성

1. `ImperialSystem-1.0.0.jar`를 Paper 서버의 `plugins/` 폴더에 넣습니다.
2. 서버를 1회 실행해 `plugins/ImperialSystem/config.yml`과 `data.db`가 생성되도록 합니다.
3. `plugins/ImperialSystem/config.yml`에 아래 항목을 입력합니다.

```yaml
discord:
  enabled: true
  token: "여기에_봇_토큰"
  guild-id: "여기에_서버_ID"

  channels:
    announcements: "여기에_공지_채널_ID"
    succession: "여기에_왕위_계승_채널_ID"

  roles:
    tsar: "여기에_차르_역할_ID"
    noble: "여기에_귀족_역할_ID"
    subject: "여기에_신민_역할_ID"
    serf: "여기에_농노_역할_ID"
```

4. 서버를 재시작합니다. 콘솔에 `[Discord] 봇 로그인 완료.`와 `[ImperialSystem] 정상 활성화되었습니다.`가 출력되면 정상입니다.

> **보안**: 실제 토큰이 적힌 `plugins/ImperialSystem/config.yml`과 `data.db`는 절대 GitHub에 업로드하지 마세요.

---

## 4. 최초 실행 및 계정 연동

1. 플레이어가 마인크래프트 서버에 접속한 상태로 Discord에서 `!마크 <마인크래프트닉네임>`을 입력합니다.
   - 미인증 상태이고 현재 접속 중이면 즉시 연동되며 기본 계급 **신민**과 Discord 역할이 지급됩니다. (오프라인이면 차단)
   - *(일회용 코드 검증을 쓰려면 `config.yml`에서 `verification.require-game-code: true`로 변경한 뒤 `/제국 인증` → `!마크 <닉네임> <인증코드>`를 사용하세요.)*
3. Discord 관리자 계정으로 `!임명 차르 @사용자`를 실행해 제1대 차르를 임명합니다.
4. Discord 관리자 계정으로 `!리스트`를 실행하면 `#제국-인원명부` 채널과 자동 갱신 Embed가 생성됩니다.
