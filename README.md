# DK moa

<p align="center">
  <img src="docs/dk-moa-icon.png" width="220" alt="DK moa 아이콘" />
</p>

**DK moa**는 안드로이드 폰에서 혼자 쓰는 개인용 SNS 스크랩북입니다.
X·인스타그램·스레드·페이스북·일반 웹에서 **공유**를 누르면 본문과 사진을 긁어와 앱 안에 인스타·X 타임라인처럼 풀폭 피드로 쌓아 줍니다.
서버·계정·결제 없이 모든 데이터는 기기 로컬(SQLite + 앱 내부 이미지 캐시)에만 저장됩니다.

## v1.0.1 변경 사항 (2026-12-30)

- **스레드(`threads.com`·`threads.net`) 본문·사진 추출 강화** — 크롤러/미리보기 User-Agent(`facebookexternalhit/1.1`, `Twitterbot/1.0`)로 OG 메타(`og:title`, `og:description`, `og:image`)를 재시도하고, 그래도 비면 앱 쿠키를 유지하는 **숨은 WebView**로 페이지를 열어 메타·본문 DOM 텍스트·`<img>`/`<video poster>`를 추출합니다. 브라우저 UA에서는 `<title>Threads</title>`만 들어오던 문제 해결.
- **인스타 릴스·게시물 대표 썸네일 확보** — 봇 UA의 `og:image`/`twitter:image`를 내부 `files/images`에 즉시 캐싱(핫링크 만료 방지). 이미지가 없으면 숨은 WebView의 `<video poster>`·대표 이미지·페이지 프레임 Bitmap 캡처(JPG)로 폴백합니다.
- **`다시 불러오기`(재수집)** — 카드의 `더보기(⋯)` 메뉴와 하단 새로고침 아이콘에서 원본 URL의 본문·사진·번역을 다시 가져옵니다. 기존 v1.0.0에 `"Threads"` 제목만으로 저장된 글·썸네일이 빠진 인스타 릴스를 업데이트 후 쉽게 채울 수 있습니다(못 가져온 항목은 기존 값 유지).
- **영어·일본어·중국어 자동 한글 번역 + `원문 보기` / `번역 보기` 토글** — 한글 비율이 낮은 외국어 본문을 저장·재수집 시 비공식 무료 Google 번역 엔드포인트(`translate.googleapis.com/translate_a/single`, 긴 글은 문단 분할)로 번역해 SQLite(`translated_body`, `show_translated`)에 캐싱합니다. 번역에 성공하면 번역을 먼저 보여 주고, 카드 본문 아래 단색 텍스트 토글로 원문과 번역을 즉시 전환합니다. 번역이 없으면 `한글 번역` 버튼으로 필요할 때 번역합니다(실패해도 원문은 그대로).
- DB 스키마 v2 자동 마이그레이션(`onUpgrade`) — 기존 글·북마크·좋아요·이미지 캐시 보존. JSON 백업/복원에도 번역 필드 포함.

## 주요 기능

- **공유 시트 자동 등록** — `ACTION_SEND`(`text/plain`, `image/*`) / `ACTION_SEND_MULTIPLE`(`image/*`). 공유하면 즉시 저장하고 본문·사진을 가져옵니다. 중복 URL은 저장 전에 안내합니다.
- **플랫폼별 추출**
  - **X / Twitter**: 공개 `api.fxtwitter.com` JSON API로 작성자·본문 전체·다중 이미지·작성 시각을 가져오고 이미지를 내부 저장소에 캐싱합니다.
  - **인스타·스레드·페북·일반 웹**: `og:title`, `og:description`, `og:image` 등 메타태그를 파싱합니다. 스레드·인스타는 봇 UA(`facebookexternalhit/1.1`)로 OG 메타를 재시도하고, 그래도 비면 앱 쿠키가 유지되는 숨은 WebView로 페이지를 실제로 열어 본문·이미지(`<video poster>`·대표 `<img>` 또는 프레임 캡처)를 가져옵니다. 로그인 벽에 막히거나 실패해도 공유 시 전달받은 원문 텍스트·제목·URL을 절대 버리지 않고 저장합니다.
- **자동 한글 번역 · `원문 보기` / `번역 보기`** — 본문이 외국어(영어·일본어·중국어 등)이면 저장/재수집 시 한글 번역을 시도해 캐싱하고, 카드 본문 아래 텍스트 토글(`원문 보기` / `번역 보기`, 미번역 시 `한글 번역`)로 즉시 전환합니다. 번역 실패는 조용히 무시되고 원문이 우선 저장됩니다.
- **다시 불러오기** — `더보기(⋯)` 메뉴 또는 하단 새로고침 아이콘으로 원본 URL에서 본문·사진·번역을 재수집합니다(실패한 항목은 기존 값 유지).
- **앱 내 WebView** — 카드에서 원문을 바로 열고, 쿠키가 유지되어 인스타·페북·스레드에 한 번 로그인하면 다음부터 바로 열립니다.
- **풀폭 미니멀 피드** — 얇은 1px 구분선, 원형 이니셜 아바타, 작성자/핸들/저장 시간, 플랫폼 선 아이콘, 더보기 메뉴. 다중 이미지는 가로 스와이프 + 점 인디케이터, 탭하면 전체 화면 뷰어.
- **하단 탭 `전체` / `좋아요` / `북마크`**
  - **좋아요**: 하트 토글(채워진 단색 하트)로 모아 보기.
  - **북마크**: 크롬 북마크처럼 **계층형 폴더**. 경로 표시줄(브레드크럼), `+ 폴더 추가`, 폴더 이름 변경/이동/삭제, 폴더별 글 개수. 폴더를 삭제해도 안의 글은 지워지지 않고 북마크 최상위(미분류)로 보존됩니다.
- **검색 & 필터** — 작성자·본문·한 줄 메모·태그·URL 실시간 검색. `전체`/`좋아요`/`북마크` 현재 화면 안에서 동작하고, 플랫폼 필터(X/인스타/스레드/페북/웹/이미지)와 태그 필터가 함께 적용됩니다. 북마크 화면에서는 폴더 이름과 담긴 글을 함께 검색합니다.
- **메모·태그·다시 공유** — 한 줄 메모와 태그 편집, 원본 URL(+제목/메모)을 다른 앱으로 다시 공유, URL 복사, 원문 열기, 삭제.
- **`+` 링크 붙여넣기** — 클립보드의 URL을 자동으로 채워 공유 없이도 바로 저장합니다. 기존 추출 로직을 그대로 재사용합니다.
- **설정** — 인앱 로그인 바로가기(인스타그램·페이스북·스레드), 저장된 로그인 쿠키/세션 초기화(확인 다이얼로그), **JSON 백업/복원**(Storage Access Framework). 백업에는 글·이미지(base64)·좋아요·북마크 폴더 트리가 모두 들어가고, 가져올 때 중복 링크는 건너뜁니다.
- **디자인** — 라이트/다크 대응, 한국어 UI, 알록달록한 컬러 이모티콘 없이 **모든 아이콘은 단색 선 VectorDrawable**. 런처 아이콘은 딥 차콜 배경 + 화이트 선의 겹쳐진 카드·북마크 모티프 어댑티브 아이콘(레거시 PNG 포함).

## 설치

1. [Releases](../../releases)에서 최신 `DK-Moa-v1.0.1.apk`를 받습니다.
2. 폰에서 파일을 열어 "출처를 알 수 없는 앱 설치"를 허용하고 설치합니다.
3. 앱을 한 번 열면 공유 시트에 **DK moa**가 나타납니다.

- 패키지명: `com.dk.moa` · 버전: `1.0.1` (versionCode 2) · minSdk 28 (Android 9) · targetSdk 34
- v1.0.0이 설치된 폰에는 같은 패키지·같은 서명키(CN=DK moa)로 그대로 덮어 업데이트됩니다. 저장된 글·북마크·좋아요·이미지 캐시와 DB는 `onUpgrade`로 보존됩니다.
- 권한: `INTERNET`만 사용 (저장소 권한 없음 — 백업/복원은 시스템 파일 선택기를 사용)

## 빌드

Gradle 없이 Android SDK 빌드 도구(`aapt2`, `javac`, `d8`, `zipalign`, `apksigner`)로 바로 빌드합니다.

```bash
# JDK 17, Android SDK platform 34 + build-tools 34.0.0 필요
export JAVA_HOME=/path/to/jdk-17
export ANDROID_HOME=/path/to/android-sdk
./build.sh          # -> downloads/DK-Moa-v1.0.1.apk (또는 프로젝트 build/)
./verify.sh         # 서명/정렬/매니페스트/공유 필터/아이콘 검증
```

- 서명 키는 저장소 밖(`~/.dk-moa-signing/dkmoa.jks`)에 자동 생성되며 저장소에 포함되지 않습니다. 기존 키를 쓰려면 `KS`, `KS_PASS` 환경변수나 저장소 밖 `*.pass` 파일을 사용하세요.
- 아이콘·벡터 리소스 재생성: `python3 tools/make_icons.py`, `python3 tools/gen_vectors.py`

## 프로젝트 구조

```
AndroidManifest.xml
src/com/dk/moa/
  MainActivity.java        전체/좋아요/북마크 피드, 검색·필터, 설정, 백업
  ShareActivity.java       ACTION_SEND 수신 + 빠른 확인 카드
  WebViewActivity.java     인앱 WebView (로그인 쿠키 유지)
  ImageViewerActivity.java 전체 화면 이미지 뷰어
  Db.java                  SQLite v2 (scraps + bookmark_folders, translated_body/show_translated)
  Extractor.java           fxtwitter JSON + OG 메타태그 파서 + 봇 UA 재시도
  WebFallback.java         숨은 WebView로 메타·DOM·이미지/프레임 추출(App 쿠키 유지)
  Translator.java          비공식 Google 번역 엔드포인트로 자동 한글 번역
  Ingest.java              저장 → 추출 → 이미지 캐시 → 번역 파이프라인 / 다시 불러오기
  Backup.java              JSON 백업/복원 (스트리밍)
  ImageStore.java / ImageLoader.java
  ShareParser.java / Platform.java / Http.java / Ui.java / Bg.java / Scrap.java
res/
  drawable/                단색 선 VectorDrawable 아이콘 + 어댑티브 아이콘 foreground
  raw/web_extract.js       숨은 WebView에서 실행하는 메타·본문·이미지 추출 스크립트
  mipmap-*/                레거시 런처 아이콘 PNG (mdpi~xxxhdpi, 원형)
  values/, values-night/   색상·테마
tools/                     아이콘/벡터 생성, APK 패키징 스크립트
docs/dk-moa-icon.png       아이콘 미리보기 (1024×1024)
```

## 알려진 한계

- 인스타그램·페이스북·스레드는 비로그인 요청에서 OG 메타를 주지 않는 경우가 있습니다. v1.0.1은 크롤러 UA(`facebookexternalhit/1.1`) 재시도 → 앱 쿠키를 쓰는 숨은 WebView 폴백 순으로 보강했지만, 비공개 계정·삭제된 글·연령 제한·로그인이 필요한 페이지는 앱 내 WebView에 로그인되어 있어야 본문·사진이 들어옵니다. 그래도 못 가져오면 공유 시 전달받은 텍스트·제목·URL만 저장됩니다.
- 숨은 WebView의 프레임 Bitmap 캡처는 기기·페이지 렌더링 상태에 따라 비거나 검게 나올 수 있는 **최후 폴백**입니다(먼저 `og:image`, `<video poster>`, 대표 `<img>`를 찾습니다).
- 자동 번역은 공식 API가 아닌 `translate.googleapis.com/translate_a/single` 무료 엔드포인트에 의존합니다. 일시적으로 차단·변경되면 번역 없이 원문만 저장되고, 피드의 `한글 번역` 버튼으로 다시 시도할 수 있습니다.
- X 추출은 `api.fxtwitter.com` 공개 API에 의존합니다. 비공개 계정·삭제된 글·보호된 글은 가져오지 못합니다.
- 서버 동기화·기기 간 자동 동기화는 없습니다. 기기 변경 시 설정의 JSON 내보내기/가져오기를 사용하세요.
- 개인용 사이드로드 앱으로, 스토어 등록·자동 업데이트는 지원하지 않습니다.
