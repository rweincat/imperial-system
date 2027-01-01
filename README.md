<div align="center">

# 👑 ImperialSystem

**러시아 제국 군주제 · 신분제 기반 Minecraft Paper 플러그인 & 내장 Discord 봇**

실제 마인크래프트 플러그인 프로젝트는 [`./ImperialSystem/`](./ImperialSystem/) 폴더 안에 들어 있으며,  
빌드 · Discord 봇 설정 · 서버 적용 · 명령어 · 문제 해결까지 상세 가이드는  
**[`ImperialSystem/README.md`](./ImperialSystem/README.md)**에서 바로 확인하실 수 있습니다.

![Java](https://img.shields.io/badge/Java-21-ED8B00?style=flat-square&logo=openjdk&logoColor=white)
![Paper](https://img.shields.io/badge/Paper-1.21.4-2B2D42?style=flat-square)
![JDA](https://img.shields.io/badge/JDA-6.8.0-5865F2?style=flat-square&logo=discord&logoColor=white)
![SQLite](https://img.shields.io/badge/Database-SQLite-003B57?style=flat-square&logo=sqlite&logoColor=white)

</div>

---

## 빠른 시작

1. **JAR 빌드**
   ```bash
   cd ImperialSystem
   gradle shadowJar
   # 산출물: ImperialSystem/build/libs/ImperialSystem-1.0.0.jar
   ```
   > GitHub Actions로 자동 빌드하려면 `ImperialSystem/` **안의 내용물**을 새 저장소 루트에 올려 주세요.

2. **Discord 봇 준비**
   - [Discord Developer Portal](https://discord.com/developers/applications)에서 봇 생성 → **토큰 발급**
   - `SERVER MEMBERS INTENT` & `MESSAGE CONTENT INTENT` **ON**
   - 권한: `View Channels`, `Send Messages`, `Embed Links`, `Read Message History`, `Manage Roles`, `Manage Channels`
   - 서버에서 **봇 역할 위치를 4개 계급 역할(`차르`, `귀족`, `신민`, `농노`)보다 위**로 배치

3. **Paper 서버 적용**
   - `ImperialSystem-1.0.0.jar`를 `plugins/` 폴더에 넣고 1회 실행 후 종료
   - `plugins/ImperialSystem/config.yml`에 토큰 · 서버 ID · 채널 ID(2개) · 역할 ID(4개) 입력 후 재시작

4. **최초 연동 및 세팅**
   - 마인크래프트 접속 상태로 Discord `!마크 <닉네임>` *(코드 방식은 `require-game-code: true`)*
   - 관리자: `!임명 차르 @사용자`, `!리스트`

---

## 문서 바로가기

- 📘 **전체 상세 README (설치 · 명령어 · 문제 해결)**: [`ImperialSystem/README.md`](./ImperialSystem/README.md)
- 🛠️ **Discord / 서버 상세 설정 가이드**: [`ImperialSystem/docs/SETUP.md`](./ImperialSystem/docs/SETUP.md)
- 📋 **기획서 및 설계 결정 기록**: [`ImperialSystem/SPEC.md`](./ImperialSystem/SPEC.md)
