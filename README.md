# 간편 PDF 편집기 (SimplePdfEditor)

안드로이드 휴대폰에서 PDF를 열고 **한 줄(Line) 단위로 본문 텍스트를 직접 수정·삭제하고 저장**할 수 있는 무료 오픈소스 기반 안드로이드 앱입니다.

## 주요 기능

- **파일 열기**: Android 파일 선택기(SAF), 다른 앱(카카오톡·메일·내 파일 등) 연결 프로그램(`ACTION_VIEW`), 최근 연 파일 목록(최대 20건)
- **특수 PDF 대응**: 비밀번호 보호 PDF 잠금 해제 지원 / 텍스트 레이어가 없는 이미지(스캔) PDF 자동 판별 및 보기 전용 안내
- **뷰어 탐색**: 세로 연속 스크롤, 핀치 확대/축소(1x~4x), 페이지 번호 이동 다이얼로그, 본문 텍스트 검색 및 하이라이트 이동
- **본문 텍스트 편집**: 편집 모드에서 수정할 줄 탭 → 하단 편집창에서 내용 수정·삭제, 글자 크기·색상 미세 조정, 실시간 미리보기, 실행 취소/다시 실행(Undo/Redo)
- **깔끔한 PDF 저장 & 공유**: 원본 콘텐츠 스트림의 해당 텍스트 연산자 제거(`PdfContentRedactor`) + 배경색 보정 + `NanumGothic-Regular.ttf` 서브셋 임베딩으로 한글 깨짐과 유령 텍스트 없이 사본 저장 / 쓰기 가능 시 원본 덮어쓰기 / 외부 앱 공유

## 기술 스택

- **Language / UI**: Kotlin, Jetpack Compose (Material 3), `minSdk 26`, `compileSdk / targetSdk 35`
- **PDF 렌더링**: Android 내장 `android.graphics.pdf.PdfRenderer` + `Mutex` + `LruCache`
- **PDF 파싱·복호화·편집 저장**: `com.tom-roush:pdfbox-android:2.0.27.0` (Apache 2.0)
- **내장 한글 폰트**: `NanumGothic-Regular.ttf` (SIL OFL)
- **로컬 저장소**: Jetpack DataStore + `kotlinx.serialization`

## 빌드 및 테스트

```bash
# 단위 테스트 (PDFBox 한글 라운드트립·복호화 테스트 포함)
./gradlew testDebugUnitTest

# 디버그 APK 빌드
./gradlew assembleDebug

# Lint 정적 검사
./gradlew lintDebug
```

생성된 APK 위치: `app/build/outputs/apk/debug/app-debug.apk`
