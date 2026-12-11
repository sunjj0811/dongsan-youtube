# 동산유튜브 1.32.0 — 로그인 쿠키 저장 보강

1.31.0의 실제 YouTube 모바일 웹 화면을 유지하면서 WebView 로그인 세션 저장 처리를 보강했습니다.
- 페이지 이동 완료 후 CookieManager.flush()
- 앱 백그라운드 이동/종료 시 onPause/onStop/onDestroy에서 쿠키 flush
- WebView onPause/onResume 생명주기 호출
- 쿠키, 캐시, 웹 저장소를 삭제하는 코드는 포함하지 않았습니다.

주의: 이 변경은 WebView가 받은 쿠키를 디스크에 저장하도록 보강합니다. YouTube/Google 서버의 세션 만료, 보안 재인증, 임베디드 WebView 로그인 제한까지 해결한다고 보장하지 않습니다. 앱 데이터 삭제나 재설치 시 로그인이 풀릴 수 있습니다.

검증: ZIP 무결성 및 XML 구문 확인. Android Gradle 빌드 및 SM-T580 실기기 테스트는 수행하지 않았습니다.
