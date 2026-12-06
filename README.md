# Vocora (보코라)

**생각나는 순간, 말하고 기록하세요.**

Vocora는 음성인식을 통해 생각이나 할 일을 빠르고 간편하게 기록할 수 있는 안드로이드 메모 애플리케이션입니다.

복잡한 카테고리와 불필요한 기능을 줄이고, 기록과 관리에 집중할 수 있도록 개발했습니다.

## 주요 기능

- **음성인식** — 음성을 텍스트로 변환하여 빠르게 메모 작성
- **텍스트 입력** — 키보드를 이용한 직접 메모 작성
- **완료 체크** — 완료된 메모에 취소선을 표시하고 이전 메모 목록으로 이동
- **이전 메모 관리** — 완료된 메모를 삭제하지 않고 보관
- **Google Drive 백업** — 개인 Google 계정을 이용한 데이터 백업
- **데이터 복원** — 백업 일자를 선택하여 누락된 메모 복원
- **간결한 인터페이스** — 누구나 쉽게 사용할 수 있는 직관적인 화면 구성

## 개발 환경

- Android Studio
- Kotlin
- Jetpack Compose
- Google Drive API
- Google OAuth 2.0

## 다운로드

최신 버전은 [Vocora GitHub Releases](https://github.com/hopeone/vocora/releases)에서 다운로드할 수 있습니다.

앱 설정에서 GitHub 업데이트를 확인할 수 있습니다. 저장소가 비공개이면 접근 권한이 있는 계정으로 브라우저에서 릴리스를 확인해야 합니다. GitHub 릴리스 태그는 `v1.6`처럼 지정하고 서명된 APK를 `vocora.apk`로 첨부합니다.

Google Play에 제출할 빌드는 `gradlew.bat :app:bundleRelease -PplayDistribution=true`로 생성합니다. 이 빌드의 업데이트 버튼은 Play 스토어를 열며 APK 설치 권한을 포함하지 않습니다.

Google Drive에 연결하려면 Google Cloud의 **Google Auth Platform → 클라이언트**에서 `com.hopeone.memora`와 설치 APK의 SHA-1을 사용하는 Android OAuth 클라이언트를 설정하고, 같은 프로젝트의 **API 및 서비스 → 라이브러리**에서 Google Drive API를 사용 설정합니다. OAuth 앱이 테스트 중이면 **대상**에서 테스트 계정을 추가합니다. Play 배포본은 Play App Signing의 앱 서명 키 SHA-1을 사용합니다. Drive 연결은 기기의 Google 계정을 선택한 뒤 Drive 권한만 요청합니다.

## 개발 목적

메모를 작성하는 과정은 간단해야 합니다.

일상에서 떠오르는 아이디어, 장보기 목록, 업무 및 할 일을 빠르게 기록하고 관리할 수 있도록 Vocora를 개발했습니다.

---

**Vocora — Remember what matters.**

Developed by Olli
