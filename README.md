# 간편 PDF 편집기 (SimplePdfEditor)

안드로이드 기기에서 PDF를 열고 **한 줄(Line) 단위로 본문 텍스트를 직접 수정·삭제하고 저장**할 수 있는 무료 오픈소스 기반 안드로이드 앱입니다.

---

## 다운로드 및 설치 (안드로이드 휴대폰)

- **간편 다운로드 페이지 (QR 코드·설치 안내 포함)**: [**https://okhjson-blip.github.io/pdf_editor_app/**](https://okhjson-blip.github.io/pdf_editor_app/)
- **최신 APK 바로 받기 (고정 링크)**: [**SimplePdfEditor-latest.apk 다운로드**](https://github.com/okhjson-blip/pdf_editor_app/releases/latest/download/SimplePdfEditor-latest.apk)
- **버전별 릴리스 목록**: [GitHub Releases](https://github.com/okhjson-blip/pdf_editor_app/releases/latest)

1. 휴대폰에서 위 **APK 바로 받기** 링크 또는 **간편 다운로드 페이지**의 버튼을 누릅니다. (Chrome *"유해한 파일일 수 있음"* 안내는 스토어 외부 APK 공통 경고이므로 **무시하고 다운로드** 선택)
2. 다운로드한 APK를 열고 안내가 나오면 해당 출처의 **알 수 없는 앱 설치 허용**(`설정 → 이 출처 허용`)을 켭니다.
3. 설치 완료 후 **간편 PDF 편집기** 앱을 실행하고 **샘플 PDF로 바로 체험하기**로 한글 편집을 바로 테스트해 보세요. (`Android 8.0 / API 26` 이상 지원, 인터넷 권한 없는 완전 오프라인 앱)

---

## 주요 기능

- **파일 열기 및 최근 목록**
  - 홈 화면 **샘플 PDF로 바로 체험하기** 내장 (앱 설치 직후 파일 없이 바로 한글 편집 체험)
  - Android 파일 선택기(SAF, `ACTION_OPEN_DOCUMENT`)로 로컬 PDF 열기
  - 외부 앱(카카오톡, 메일, 내 파일 등)에서 PDF 연결(`ACTION_VIEW`) 및 **공유하기(`ACTION_SEND`)**로 바로 열기
  - 최근 연 파일 목록 자동 저장 및 관리 (최대 20건, Jetpack DataStore)
- **특수 PDF 대응**
  - 비밀번호 보호 PDF 감지 및 잠금 해제 다이얼로그 지원
  - 텍스트 레이어가 없는 스캔/이미지 PDF 자동 판별 및 보기 전용 안내
- **뷰어 탐색**
  - 세로 연속 스크롤 및 핀치 확대/축소(`1x` ~ `4x`)
  - 페이지 번호 직접 이동 다이얼로그
  - 본문 텍스트 검색, 결과 하이라이트 및 이전/다음 결과 이동
- **본문 텍스트 편집**
  - 편집 모드에서 수정할 텍스트 줄을 탭하여 하단 시트에서 내용 수정 또는 삭제
  - 글자 크기 및 텍스트 색상 미세 조정, 실시간 미리보기
  - 편집 이력 실행 취소 / 다시 실행(Undo / Redo)
- **깔끔한 PDF 저장 및 공유**
  - 원본 콘텐츠 스트림에서 수정 영역의 텍스트 연산자 제거(`PdfContentRedactor`)로 복사·검색 시 유령 텍스트 방지
  - 배경색 보정 및 `NanumGothic-Regular.ttf` 서브셋 임베딩(`PDType0Font`, `embedSubset = true`)으로 한글 깨짐과 파일 용량 급증 방지
  - 사본 저장, 쓰기 가능 URI 원본 덮어쓰기, `FileProvider` 기반 외부 앱 공유 지원

---

## 기술 스택

| 영역 | 기술 / 라이브러리 | 버전 |
| --- | --- | --- |
| Language & UI | Kotlin, Jetpack Compose (Material 3) | Kotlin `2.1.0`, Compose BOM `2025.02.00` |
| Android SDK | AGP, `minSdk 26`, `compileSdk / targetSdk 35` | AGP `8.7.3` |
| PDF 렌더링 | Android 내장 `android.graphics.pdf.PdfRenderer` + `Mutex` + `LruCache` | Android Framework |
| PDF 파싱·편집 | `com.tom-roush:pdfbox-android` (Apache 2.0) | `2.0.27.0` |
| 로컬 저장소 | Jetpack DataStore Preferences + `kotlinx.serialization` | DataStore `1.1.2`, Serialization `1.7.3` |
| 비동기 처리 | Kotlin Coroutines | `1.9.0` |
| 한글 폰트 | `NanumGothic-Regular.ttf` (SIL OFL) | - |
| 테스트 | JUnit 4, Robolectric, Coroutines Test | JUnit `4.13.2`, Robolectric `4.14.1` |

---

## 프로젝트 구조

```text
.
├── app/
│   ├── build.gradle.kts
│   └── src/
│       ├── main/
│       │   ├── AndroidManifest.xml
│       │   ├── assets/fonts/
│       │   │   └── NanumGothic-Regular.ttf      # 빌드 시 Gradle이 자동 다운로드 (Git 제외)
│       │   ├── java/com/simplepdf/editor/
│       │   │   ├── MainActivity.kt
│       │   │   ├── PdfEditorApp.kt
│       │   │   ├── data/
│       │   │   │   ├── pdf/
│       │   │   │   │   ├── LineGrouper.kt           # 추출 글자를 줄 단위로 병합
│       │   │   │   │   ├── PdfContentRedactor.kt    # 수정 영역 원본 텍스트 연산자 제거
│       │   │   │   │   ├── PdfCoordinateMapper.kt   # PDF 좌표 ↔ 화면 좌표 변환
│       │   │   │   │   ├── PdfRenderEngine.kt       # PdfRenderer 기반 페이지 비트맵 렌더링·캐시
│       │   │   │   │   ├── PdfSessionManager.kt     # PDF 문서 세션·복호화·임시 파일 관리
│       │   │   │   │   ├── PdfTextExtractor.kt      # PDFBox 기반 텍스트·좌표 추출
│       │   │   │   │   └── PdfTextWriter.kt         # 배경 보정 및 서브셋 폰트 텍스트 패치 저장
│       │   │   │   └── storage/
│       │   │   │       ├── RecentFilesRepository.kt # 최근 파일 목록 DataStore 저장소
│       │   │       └── SafFileHelper.kt         # SAF 읽기/쓰기 및 공유 헬퍼
│       │   │   ├── domain/
│       │   │   │   ├── UndoRedoManager.kt
│       │   │   │   └── model/PdfModels.kt
│       │   │   └── ui/
│       │   │       ├── home/                        # 홈 화면(파일 열기, 최근 목록)
│       │   │       ├── theme/                       # Material 3 테마
│       │   │       └── viewer/                      # 뷰어 화면, 비밀번호/편집 시트, ViewModel
│       │   └── res/
│       └── test/java/com/simplepdf/editor/          # 단위 테스트 및 Robolectric PDF 라운드트립 테스트
├── gradle/
│   ├── libs.versions.toml
│   └── wrapper/
├── build.gradle.kts
├── gradle.properties
└── settings.gradle.kts
```

---

## 시작하기

### 사전 요구 사항

- **JDK 17** 이상 (`compileOptions` / `jvmTarget = 17`)
- **Android SDK** (`compileSdk 35`, Build-Tools 35)
- Gradle 힙은 `gradle.properties`의 `org.gradle.jvmargs`로 지정됩니다. D8 dex 병합이 메모리 부족으로 실패하면 해당 값을 올립니다.
- `local.properties`에 로컬 Android SDK 경로 지정 (Git 제외 대상):
  ```properties
  sdk.dir=C\:\\path\\to\\Android\\Sdk
  ```

### 한글 폰트 에셋 자동 다운로드

PDF 텍스트 저장 기능(`PdfTextWriter`)은 `app/src/main/assets/fonts/NanumGothic-Regular.ttf` (SIL OFL) 폰트를 사용합니다.  
해당 바이너리 폰트는 Git 저장소에서 제외되어 있으며, `./gradlew assembleDebug` 또는 `./gradlew testDebugUnitTest` 실행 시 `downloadNanumGothicFont` 태스크가 [Google Fonts](https://github.com/google/fonts/tree/main/ofl/nanumgothic)에서 자동으로 다운로드하고 SHA-256 무결성 검증 후 배치합니다.

- 폰트만 먼저 내려받으려면:
  ```bash
  ./gradlew :app:downloadNanumGothicFont
  ```
- 오프라인·폐쇄망 환경에서는 `NanumGothic-Regular.ttf` 파일을 수동으로 `app/src/main/assets/fonts/NanumGothic-Regular.ttf`에 두면 다운로드를 건너뛰고 바로 빌드됩니다.

### 빌드 및 테스트

```bash
# 단위 테스트 실행 (PDFBox 한글 라운드트립·복호화 테스트 포함)
./gradlew testDebugUnitTest

# 디버그 APK 빌드
./gradlew assembleDebug

# 릴리스 APK 빌드 (아래 서명 설정이 있으면 서명된 APK 생성)
./gradlew assembleRelease

# Lint 정적 검사
./gradlew lintDebug
```

Windows PowerShell / CMD 환경에서는 `./gradlew` 대신 `.\gradlew.bat`을 사용합니다.

- 디버그 APK 경로: `app/build/outputs/apk/debug/app-debug.apk`
- 릴리스 APK 경로: `app/build/outputs/apk/release/app-release.apk`
- 연결된 안드로이드 기기 설치:
  ```bash
  adb install -r app/build/outputs/apk/release/app-release.apk
  ```

### 릴리스 서명 (사이드로드)

서명 키와 비밀번호는 Git에 넣지 않습니다. 로컬 `keystore.properties` 또는 환경 변수로만 제공합니다.

1. 키스토어를 저장소 밖 경로에 만듭니다.
   ```bash
   keytool -genkeypair -v -keystore "$HOME/.android-signing/pdf-editor-release.jks" \
     -alias pdfeditor -keyalg RSA -keysize 2048 -validity 10000
   ```
2. 저장소 루트에 `keystore.properties`를 두고 실제 값으로 채웁니다. 이 파일은 Git 제외 대상입니다.
   ```properties
   storeFile=/absolute/path/to/pdf-editor-release.jks
   storePassword=...
   keyAlias=pdfeditor
   keyPassword=...
   ```
   같은 값을 `ANDROID_KEYSTORE_PATH`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD` 환경 변수로도 줄 수 있습니다.
3. `./gradlew assembleRelease`를 실행합니다. 서명 설정이 없으면 서명되지 않은 APK가 나오며, 그 파일은 휴대폰에 설치할 수 없습니다.

휴대폰에 파일을 옮겨 설치할 때는 설정에서 해당 출처의 알 수 없는 앱 설치를 허용한 뒤 APK를 열고, 앱 이름 **간편 PDF 편집기**로 실행합니다.

### GitHub Actions CI/CD 및 자동 릴리스

- **CI (`.github/workflows/ci.yml`)**: `main` 브랜치 푸시·PR 시 단위 테스트(`testDebugUnitTest`), Lint(`lintDebug`), 디버그 APK 빌드를 자동 실행합니다.
- **Release (`.github/workflows/release.yml`)**: `v*` 태그 푸시(또는 수동 `workflow_dispatch`) 시 R8 최적화·리소스 축소가 적용된 서명 APK를 빌드하고 `apksigner` v2 서명 검증 및 SHA-256 체크섬 파일 생성 후 GitHub Releases에 자동 업로드합니다.

필수 GitHub Actions Secrets (`Settings → Secrets and variables → Actions`):

| Secret 이름 | 설명 |
| --- | --- |
| `ANDROID_KEYSTORE_BASE64` | 릴리스 키스토어(`.jks`) 파일을 `base64 -w 0`으로 인코딩한 값 |
| `ANDROID_KEYSTORE_PASSWORD` | 키스토어 비밀번호 |
| `ANDROID_KEY_ALIAS` | 키 별칭(예: `pdfeditor`) |
| `ANDROID_KEY_PASSWORD` | 키 비밀번호 |

새 버전 배포 방법:
```bash
git tag -a v1.0.1 -m "Release v1.0.1"
git push origin v1.0.1
```

> **참고**: 서명 키스토어 원본은 Git에 절대 올리지 말고 안전한 장소에 별도 백업하세요. 기존 키와 다른 키로 교체하면 휴대폰에 설치된 이전 버전 위로 덮어쓰기 업데이트가 불가능하므로 기존 앱 삭제 후 새 APK를 설치해야 합니다.

---

## 텍스트 편집 동작 방식

1. **추출**: `PdfTextExtractor`와 `LineGrouper`가 페이지 내 글자 좌표를 분석해 편집 가능한 줄(`EditableTextLine`) 단위로 묶습니다.
2. **원본 제거**: 저장 시 `PdfContentRedactor`가 수정·삭제 대상 영역의 기존 텍스트 연산자를 콘텐츠 스트림에서 제거해 유령 텍스트를 없앱니다.
3. **재작성**: `PdfTextWriter`가 주변 배경색으로 영역을 보정한 뒤, `NanumGothic-Regular.ttf` 서브셋 폰트로 수정된 텍스트를 기록하고 무결성 검사(`PDDocument.load`)를 거쳐 출력 파일을 생성합니다.

---

## 참고 및 제한 사항

- 스캔된 이미지 기반 PDF(OCR 텍스트 레이어가 없는 문서)는 텍스트 편집이 불가하며 보기 전용으로 열립니다.
- 원본 폰트와 정확히 동일한 서체 대신 내장 한글·영문 TTF(`NanumGothic-Regular.ttf`)로 수정된 줄이 기록됩니다.
- 본 프로젝트는 Apache 2.0(`pdfbox-android`) 및 SIL OFL(`NanumGothic`) 오픈소스 구성요소를 사용합니다.
