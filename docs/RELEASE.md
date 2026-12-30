# 보코라 GitHub Actions 배포 안내

- 일반 push/PR에서는 디버그 APK 빌드, 단위 테스트, UI 테스트 소스 컴파일만 수행합니다. 자동 게시하지 않습니다.
- Android SDK 37을 설치할 수 있는 GitHub 호스팅 러너가 필요합니다. 기기 UI 테스트는 별도 실행이 필요합니다.
- 최초 한 번 GitHub 저장소 Settings → Secrets and variables → Actions에서 다음 Repository secrets를 등록합니다.
  - VOCORA_KEYSTORE_BASE64: 기존 APK 서명에 사용한 JKS/keystore 파일의 Base64 문자열
  - VOCORA_STORE_PASSWORD: 키스토어 비밀번호
  - VOCORA_KEY_ALIAS: 기존 키 별칭
  - VOCORA_KEY_PASSWORD: 기존 키 비밀번호
  - VOCORA_GOOGLE_WEB_CLIENT_ID: 기존 빌드에 설정값이 있는 경우만 등록
- 새 키를 만들지 않고 기존 배포본의 키를 사용합니다. 비밀번호와 키를 Git 저장소, 로그, 메신저에 올리지 않습니다.
- Windows PowerShell에서 기존 서명키 파일을 Base64로 복사할 때: `[Convert]::ToBase64String([IO.File]::ReadAllBytes("기존 서명키 절대경로")) | Set-Clipboard`. 등록 후 클립보드를 비웁니다.
- Actions → Vocora Android CI and release → Run workflow → main 선택 → publish 체크 → Run workflow.
- APK 서명 인증서가 기존 v1.8 APK와 동일해야 게시됩니다. 기존 APK의 파일 해시도 검증합니다.
- GitHub Release에는 vocora.apk 및 Play 배포용 vocora.aab가 추가됩니다. Play Console 업로드는 별도 작업이며, Play 등록 업로드키가 GitHub 배포용 키와 다르면 별도 키 구성이 필요합니다.
- 이미 존재하는 태그/릴리즈는 덮어쓰지 않습니다. 빌드나 검증이 실패하면 배포하지 않습니다.
- 게시 전 GitHub 릴리스의 기존 데이터와 앱 서명키를 유지합니다.
