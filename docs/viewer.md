# PhotoViewer (클라이언트 파트) 기능 및 구성 정리

## 1. 역할 및 개요

`PhotoViewer`는 **`PhotoBlogServer`와 HTTP/REST 통신을 수행하는 Android 네이티브 클라이언트 애플리케이션**입니다.

- **게시물 동기화 및 조회**: 서버에 등록된 침입/감지 게시물 목록 및 이미지를 다운로드해 목록과 상세 화면으로 표시하고, 제목 기준 로컬 검색 필터링 제공
- **새 이미지 게시**: Android 갤러리(Photo Picker)에서 이미지를 선택해 제목·내용과 함께 서버에 `multipart/form-data`로 업로드
- **카메라 객체 일치 기반 수정·삭제 인증**: 게시물을 수정하거나 삭제하기 전, `CameraX` 전면 카메라 프리뷰에서 3초 주기로 프레임을 캡처해 서버(`POST /frame/`)로 전송하고 게시물 객체와 일치할 때만 수정/삭제를 허용

---

## 2. 기술 스택 및 빌드 환경

- **언어 / Java 버전**: Java (`JavaVersion.VERSION_11`) ([app/build.gradle.kts](../PhotoViewer/app/build.gradle.kts))
- **Android SDK / 빌드 설정**:
  - `applicationId`: `"com.cookandroid.photoviewer"`
  - `minSdk = 33`, `targetSdk = 36`, `compileSdk = 36`, AGP `9.0.1`
- **주요 의존성 라이브러리** ([libs.versions.toml](../PhotoViewer/gradle/libs.versions.toml), [app/build.gradle.kts](../PhotoViewer/app/build.gradle.kts)):
  - AndroidX UI: `appcompat` (`1.8.0`), `material` (`1.14.0`), `activity` (`1.13.0`), `constraintlayout` (`2.2.2`), `recyclerview` (`1.4.0`)
  - CameraX: `camera-camera2`, `camera-lifecycle`, `camera-view` (`1.4.2`)
- **네트워크 및 비동기 처리**:
  - 표준 `java.net.HttpURLConnection` 기반 REST API 요청 (`GET`, `POST`, `PATCH`, `DELETE`)
  - `android.os.AsyncTask`를 통한 백그라운드 네트워크/이미지 디코딩 처리
  - `org.json` (`JSONArray`, `JSONObject`) 기반 JSON 파싱 및 생성
  - 토큰 인증: `Authorization: Token bf46b8f9337d1d27b4ef2511514c798be1a954b8` 헤더 사용 (`MainActivity`, `PostActivity`, `DetailActivity`, `EditActivity`)
- **권한 및 네트워크 보안 설정** ([AndroidManifest.xml](../PhotoViewer/app/src/main/AndroidManifest.xml), [network_security_config.xml](../PhotoViewer/app/src/main/res/xml/network_security_config.xml)):
  - 선언 권한: `INTERNET`, `WRITE_EXTERNAL_STORAGE`, `READ_EXTERNAL_STORAGE`, `MANAGE_EXTERNAL_STORAGE`, `CAMERA`
  - `network_security_config.xml`에서 `cleartextTrafficPermitted="true"`로 설정하여 로컬 HTTP(`http://10.0.2.2:8000` 등) 평문 통신 허용

---

## 3. 디렉터리 및 클래스 / 레이아웃 구성

```text
PhotoViewer/
├── build.gradle.kts / settings.gradle.kts / gradle/libs.versions.toml
└── app/
    ├── build.gradle.kts
    └── src/main/
        ├── AndroidManifest.xml                   # 권한 및 5개 Activity 등록 (MainActivity가 LAUNCHER)
        ├── java/com/cookandroid/photoviewer/
        │   ├── ApiConfig.java                    # 서버 기본 URL 및 API 엔드포인트 상수 정의
        │   ├── PostItem.java                     # 게시물 1건의 클라이언트 데이터 모델
        │   ├── ImageAdapter.java                 # RecyclerView 어댑터 및 아이템 클릭 콜백 인터페이스
        │   ├── MainActivity.java                 # 메인 목록, 서버 동기화, 제목 검색, 업로드 화면 이동
        │   ├── PostActivity.java                 # 이미지 선택 및 신규 게시물 멀티파트 업로드
        │   ├── DetailActivity.java               # 게시물 상세 조회 및 수정/삭제 전 카메라 검증 호출
        │   ├── EditActivity.java                 # 기존 게시물 제목·내용 PATCH 수정
        │   └── CameraActivity.java               # CameraX 전면 카메라 프리뷰 및 3초 주기 프레임 검증
        └── res/
            ├── layout/
            │   ├── activity_main.xml             # 동기화/게시 버튼, 검색 입력창, RecyclerView
            │   ├── item_image.xml                # 리스트 아이템 (ImageView, 제목, 날짜)
            │   ├── activity_post.xml             # 제목/내용 입력창, 이미지 선택 버튼, 미리보기, 게시 버튼
            │   ├── activity_detail.xml           # 원본 이미지, 제목, 날짜, 본문, 수정/삭제 버튼
            │   ├── activity_edit.xml             # 수정용 제목/내용 입력창, 저장 버튼
            │   └── activity_camera.xml           # CameraX PreviewView + 상단 상태 안내 TextView
            └── xml/
                └── network_security_config.xml   # HTTP 평문 트래픽 허용 설정
```

---

## 4. 화면 및 기능별 상세 구성

### 4.1 API 설정 및 데이터 모델

- **`ApiConfig`** ([ApiConfig.java](../PhotoViewer/app/src/main/java/com/cookandroid/photoviewer/ApiConfig.java)):
  - `SITE_URL`: `"https://alstjde241.pythonanywhere.com"` (에뮬레이터 로컬 테스트용 `"http://10.0.2.2:8000"` 주석 포함)
  - `POST_URL`: `SITE_URL + "/api_root/Post/"`
  - `FRAME_URL`: `SITE_URL + "/frame/"`
- **`PostItem`** ([PostItem.java](../PhotoViewer/app/src/main/java/com/cookandroid/photoviewer/PostItem.java)):
  - 필드: `id` (`int`), `title`, `text`, `date`, `imageUrl` (`String`), `image` (`Bitmap`)

### 4.2 메인 목록·동기화·검색 (`MainActivity` & `ImageAdapter`)

- **파일**: [MainActivity.java](../PhotoViewer/app/src/main/java/com/cookandroid/photoviewer/MainActivity.java), [ImageAdapter.java](../PhotoViewer/app/src/main/java/com/cookandroid/photoviewer/ImageAdapter.java), [activity_main.xml](../PhotoViewer/app/src/main/res/layout/activity_main.xml)
- **서버 동기화 (`onClickDownload` -> `CloudImage`)**:
  - `GET /api_root/Post/` 요청으로 JSON 배열 응답을 수신
  - 각 항목의 `image` URL 중 `"127.0.0.1"` 또는 `"localhost"` 문자열을 Android 에뮬레이터용 호스트 `"10.0.2.2"`로 치환한 뒤 이미지를 다운로드해 `BitmapFactory.decodeStream()`으로 디코딩
  - `published_date`가 `null`이면 `created_date`를 대체 사용하며, 앞 16자리에서 `"T"`를 공백으로 치환(`yyyy-MM-dd HH:mm`)해 `PostItem` 생성
  - 로드 완료 시 상태 텍스트를 `"이미지 로드 성공!"` 또는 `"불러올 이미지가 없습니다."`로 갱신
- **제목 검색 (`onClickSearch` -> `showPosts`)**:
  - 메모리에 저장된 `allPosts` 목록에서 `searchText` 입력값(소문자 변환)이 `post.title`에 포함된 항목만 필터링하여 `RecyclerView`(`LinearLayoutManager`)에 바인딩
- **상세 이동 및 결과 갱신 (`openDetail`)**:
  - 리스트 아이템 클릭 시 `id`, `title`, `text`, `date`, `imageUrl`을 `Intent`에 담아 `DetailActivity` 실행
  - `DetailActivity`에서 수정 또는 삭제가 완료되어 `RESULT_OK`가 반환되면 자동으로 `onClickDownload(null)`을 호출해 목록을 재동기화

### 4.3 신규 게시물 업로드 (`PostActivity`)

- **파일**: [PostActivity.java](../PhotoViewer/app/src/main/java/com/cookandroid/photoviewer/PostActivity.java), [activity_post.xml](../PhotoViewer/app/src/main/res/layout/activity_post.xml)
- **이미지 선택 (`onClickSelectImage`)**:
  - `ActivityResultContracts.PickVisualMedia` (`ImageOnly`)를 실행해 사용자가 선택한 이미지 URI를 `imagePreview`에 표시
- **멀티파트 업로드 (`onClickPost` -> `PutPost`)**:
  - 제목·내용·이미지 누락 여부를 확인한 뒤 `POST /api_root/Post/`로 `multipart/form-data` 전송
  - 전송 폼 필드: `author` (`"1"`), `title`, `text`, `published_date` (`OffsetDateTime.now().withNano(0).toString()`), `image` (MIME 타입이 `image/png`이면 `upload.png`, 그 외 `upload.jpg`)
  - 응답 코드 `201 Created` 수신 시 `"게시 성공!"` 토스트 출력 후 화면 종료

### 4.4 상세 조회 및 수정·삭제 인증 게이트 (`DetailActivity`)

- **파일**: [DetailActivity.java](../PhotoViewer/app/src/main/java/com/cookandroid/photoviewer/DetailActivity.java), [activity_detail.xml](../PhotoViewer/app/src/main/res/layout/activity_detail.xml)
- **상세 표시**: 전달받은 제목, 날짜, 본문을 출력하고 `LoadImage` (`AsyncTask`)로 `imageUrl`에서 이미지를 비동기 로드
- **수정 흐름 (`onClickEdit` -> `verifyEdit` -> `openEdit`)**:
  1. `수정` 버튼 클릭 시 곧바로 수정 화면을 열지 않고 `postId`를 담은 `CameraActivity`를 먼저 실행
  2. 카메라 객체 인증이 통과(`RESULT_OK`)하면 `EditActivity` 실행
  3. `EditActivity`에서 수정이 완료(`RESULT_OK`)되면 상세 화면의 제목/본문을 즉시 갱신하고 `MainActivity`에도 `RESULT_OK` 전달
- **삭제 흐름 (`onClickDelete` -> `verifyDelete` -> `DeletePost`)**:
  1. `삭제` 버튼 클릭 시 `"이 게시물을 삭제할까요?"` 확인 `AlertDialog` 표시
  2. 사용자가 `삭제`를 누르면 `CameraActivity` 실행
  3. 카메라 객체 인증 통과(`RESULT_OK`) 시 `DELETE /api_root/Post/<postId>/` 요청 수행, `204 No Content` 응답 시 `"삭제되었습니다"` 알림 후 종료

### 4.5 게시물 내용 수정 (`EditActivity`)

- **파일**: [EditActivity.java](../PhotoViewer/app/src/main/java/com/cookandroid/photoviewer/EditActivity.java), [activity_edit.xml](../PhotoViewer/app/src/main/res/layout/activity_edit.xml)
- 제목과 본문을 입력받아 `UpdatePost` (`AsyncTask`)로 `PATCH /api_root/Post/<postId>/`에 JSON(`{"title": ..., "text": ...}`) 요청 전송
- 응답 코드 `200 OK` 수신 시 수정된 `title`, `text`를 결과 `Intent`에 담아 `RESULT_OK`로 반환

### 4.6 실시간 카메라 프레임 검증 (`CameraActivity`)

- **파일**: [CameraActivity.java](../PhotoViewer/app/src/main/java/com/cookandroid/photoviewer/CameraActivity.java), [activity_camera.xml](../PhotoViewer/app/src/main/res/layout/activity_camera.xml)
- **권한 및 카메라 프리뷰**:
  - 진입 시 `Manifest.permission.CAMERA` 런타임 권한을 요청하고, 승인되면 `ProcessCameraProvider`로 `CameraSelector.DEFAULT_FRONT_CAMERA` (전면 카메라) `Preview`를 `PreviewView`에 바인딩
- **주기적 프레임 전송 (`sendFrame` -> `SendFrame`)**:
  - `onResume()`에서 메인 스레드 `Handler`를 통해 `INTERVAL_MS = 3000` (3초) 간격으로 `sendFrame` 반복 예약 (`onPause()`에서 콜백 제거)
  - `previewView.getBitmap()`으로 현재 프리뷰 프레임을 획득해 가로 `FRAME_WIDTH = 480`px 기준 비율 유지 리사이징 후 JPEG(품질 `80`)으로 압축
  - `POST /frame/` (`ApiConfig.FRAME_URL`)에 `post_id`와 `image`(`frame.jpg`)를 `multipart/form-data`로 전송 (참고: `SendFrame` 요청에는 `Authorization` 헤더를 포함하지 않음)
- **검증 결과 처리**:
  - 서버 JSON 응답에서 `matched` 불리언 값을 파싱
  - `true`이면 `setResult(RESULT_OK)` 설정 후 즉시 `finish()`하여 수정 또는 삭제 작업 진행
  - `false`이면 상단 상태 텍스트를 `"전송 <sentCount>회 (일치하는 객체 없음)"`으로 갱신하며 다음 3초 주기에 재시도
