# 변경 이력

## 2027-01-02 — 보코라 1.9 (빌드 10)

- PR #1 병합본(2d07bb7)에서 GitHub용 APK와 Play용 AAB를 빌드했습니다. 디버그 단위 테스트 3개가 통과했습니다.
- 두 파일의 서명을 검증하고 v1.8 공개 APK와 인증서가 일치함을 확인했습니다. 업로드한 파일의 SHA-256을 대조한 뒤 [v1.9 릴리즈](https://github.com/hopeone/vocora/releases/tag/v1.9)를 공개했습니다.

## 1.9 (빌드 10) — 2026-12-30

- MemoScreen.kt에서 새 메모 저장 성공 후 Room 목록에 반영되면 자동으로 맨 위로 이동하도록 수정했습니다. 새 등록 시 검색어를 초기화하며 기존 메모 수정·삭제·완료는 스크롤을 강제로 변경하지 않습니다.
- MemoScrollTest.kt에 새 메모 등록 시 맨 위로 이동하는 UI 회귀 테스트를 추가했습니다.
- GitHub Actions에서 디버그 빌드·테스트와 기존 서명키를 이용한 수동 릴리즈 배포 구성을 추가했습니다. 서명키 등록과 실제 배포는 별도 확인이 필요합니다.

## 1.8 (빌드 9) — 2026-12-25

- Color.kt, Theme.kt, MemoScreen.kt에서 세이지 그린 색상과 카드 테두리를 적용하고 완료 메모를 회색 취소선으로 구분했습니다.
- Type.kt에 Pretendard 세 굵기를 등록하고 메모와 백업 화면(BackupActivity.kt)의 날짜·시간에 고정폭 숫자를 적용했습니다.
- KoreanSpeechRecognizer.kt와 MemoScreen.kt에서 음성 인식 중간 결과를 미리 보여 주고 최종 결과만 편집창에 전달합니다.
- app/build.gradle.kts에서 버전을 1.8(9)로 변경하고 디버그 앱을 별도 패키지(.debug)로 분리했습니다.
- 디버그 strings.xml에 Vocora Dev 이름을 지정하고 AndroidManifest.xml의 위젯 연결과 ExampleInstrumentedTest.kt의 패키지 검사를 빌드별로 맞췄습니다.

## 1.7 (빌드 8) — 2026-12-06

- Google Drive 백업과 복원을 다시 제공하고, 기기 이름과 모델, 백업 시각, 메모 개수, 앱 버전을 백업 목록에서 확인할 수 있도록 했습니다.
- Google 계정 선택, Drive 권한 요청, 연결 해제와 인증 초기화를 제공하고, 기존 메모를 보존하는 복원 방식을 적용했습니다.
- 설정에 현재 버전과 업데이트 확인을 추가했습니다. GitHub 배포본과 Google Play 배포본은 각 배포 경로에서 업데이트합니다.
- 기존 보코라 앱 위에 설치할 수 있도록 패키지명과 릴리스 서명키를 유지하고 빌드 번호를 8로 높였습니다.

## 1.6 (빌드 7) — 2026-12-06 Google 계정 연결 수정

- `GoogleBackupAccount.kt`에서 기기의 Google 계정 선택과 Drive 권한 요청으로 연결 흐름을 변경했습니다.
- `BackupActivity.kt`에서 Drive 조회 성공 후 연결 상태를 저장하고, 권한 오류 코드와 승인 응답 누락을 구분합니다. 인증 초기화는 메모와 기기 이름을 유지합니다.

## 1.6 (빌드 7) — 2026-12-06

- `MainActivity.kt`와 `BackupActivity.kt`에서 Google Drive 설정을 다시 열고, 계정 연결·해제·인증 초기화와 기기 이름 저장을 제공했습니다.
- `DriveBackup.kt`에서 기기 이름, 모델, 백업 시각, 메모 수, 앱 버전을 확인할 수 있도록 했습니다. 복원 전 확인창을 표시하며 기존 메모와 완료 상태는 유지하고 누락된 메모만 추가합니다.
- `ReleaseUpdates.kt`에서 현재 버전 표시와 GitHub 릴리스 업데이트 흐름을 추가했습니다. GitHub 배포 빌드는 서명과 패키지를 확인한 후 시스템 설치 화면을 열고, Play 배포 빌드는 Play 스토어로 연결합니다. 비공개 GitHub 릴리스는 브라우저에서 로그인해 확인할 수 있습니다.

## 1.5 (빌드 6) — 2026-12-02 실행 오류 수정

- `app/build.gradle.kts`에서 릴리스 빌드의 패키지 범위 R8 최적화를 해제해 AndroidX 초기화 중 발생한 클래스 접근 오류를 방지했습니다.

## 1.5 (빌드 6) — 2026-12-02

- 앱 이름을 Memora(메모라)에서 Vocora(보코라)로 변경했습니다.
- Android Studio 프로젝트명을 `vocora`로 변경하고, 앱 및 위젯 표시 이름에 새 이름을 적용했습니다.
- 릴리스 APK 배포 파일명을 `vocora.apk`로 지정하고, README의 다운로드 안내를 Vocora GitHub Releases에 연결했습니다.
