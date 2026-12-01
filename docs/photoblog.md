# PhotoBlogServer (서버 파트) 기능 및 구성 정리

## 1. 역할 및 개요

`PhotoBlogServer`는 **Django 및 Django REST Framework(DRF) 기반의 백엔드 웹/API 서버**이자, **OpenCV DNN 기반의 서버 측 YOLOv5 ONNX 객체 검출·검증 서버** 역할을 수행합니다.

- **웹 블로그 기능**: 게시된 이미지와 글을 웹 브라우저로 열람하고 작성·수정할 수 있는 Django 템플릿 기반 웹 서비스 제공
- **REST API 서비스**: 엣지 디바이스(`YOLOv5`)가 감지한 이미지와 메타데이터를 등록하고, 모바일 클라이언트(`PhotoViewer`)가 게시물을 조회·업로드·수정·삭제할 수 있는 API 제공
- **객체 라벨링 및 프레임 검증**: 이미지 업로드 시 서버 자체 ONNX 모델(`yolov5s.onnx`)로 객체 라벨을 추출·저장하고, 클라이언트 수정/삭제 요청 전 카메라 프레임(`POST /frame/`)과 게시물 라벨의 일치 여부를 판별하여 접근을 검증

---

## 2. 기술 스택 및 환경

- **프레임워크**: Django `6.1.1`, Django REST Framework `3.18.1`, `rest_framework.authtoken` ([../requirements.txt](../requirements.txt), [settings.py](../PhotoBlogServer/mysite/settings.py))
- **언어 / 런타임 유틸리티**: `asgiref==3.12.1`, `sqlparse==0.6.0`
- **이미지 처리 및 추론**:
  - `pillow==12.3.0`: EXIF 방향 보정(`ImageOps.exif_transpose`), 리사이징(`thumbnail`), 레터박스 캔버스 생성
  - `opencv-python-headless==5.0.0.93`: `cv2.dnn.readNetFromONNX`를 이용한 YOLOv5 ONNX 모델 로드 및 추론
  - `numpy==2.5.4`: 이미지 배열 변환 및 클래스 스코어 연산
- **데이터베이스**: SQLite3 (`PhotoBlogServer/db.sqlite3`)
- **네트워크 및 지역 설정** ([settings.py](../PhotoBlogServer/mysite/settings.py)):
  - `ALLOWED_HOSTS`: `['127.0.0.1', '10.0.2.2', '.pythonanywhere.com']` (로컬, Android 에뮬레이터 루프백, PythonAnywhere 배포 호스트 허용)
  - `TIME_ZONE`: `'Asia/Seoul'`, `USE_TZ = True`
  - `DEBUG = True`
  - `REST_FRAMEWORK`: `PAGE_SIZE = 10`, `DEFAULT_PERMISSION_CLASSES` 비활성화(주석 처리 상태)

---

## 3. 디렉터리 및 파일 구성

```text
PhotoBlogServer/
├── db.sqlite3                      # SQLite 데이터베이스 파일
├── manage.py                       # Django 관리 명령 실행 스크립트
├── mysite/                         # Django 프로젝트 루트 설정 패키지
│   ├── __init__.py
│   ├── settings.py                 # 앱 등록, DB, 미디어/정적 경로, ALLOWED_HOSTS 등 설정
│   ├── urls.py                     # 루트 URL 라우팅 (admin, blog, api-token-auth, static/media 서빙)
│   ├── wsgi.py                     # WSGI 엔트리포인트
│   └── asgi.py                     # ASGI 엔트리포인트
├── blog/                           # 핵심 블로그 및 REST API 애플리케이션
│   ├── models.py                   # Post 데이터 모델 정의
│   ├── serializers.py              # PostSerializer 정의 (DRF 직렬화)
│   ├── views.py                    # 웹 뷰, DRF ModelViewSet(IntruderImage), YOLO 추론/프레임 검증 로직
│   ├── urls.py                     # 웹 뷰 및 DRF DefaultRouter(/api_root/Post/) 라우팅
│   ├── forms.py                    # 웹 폼(PostForm) 정의
│   ├── admin.py                    # Django Admin에 Post 모델 등록
│   ├── apps.py                     # 앱 설정
│   ├── tests.py                    # 테스트 파일
│   ├── migrations/                 # DB 스키마 마이그레이션 이력 (0001 ~ 0004)
│   ├── static/css/blog.css         # 웹 블로그 스타일시트
│   └── templates/blog/             # HTML 템플릿 (base, post_list, post_detail, post_edit, js_test)
├── yolov5/                         # 서버 측 객체 검출 리소스
│   ├── yolov5s.onnx                # OpenCV DNN 추론용 YOLOv5s ONNX 모델
│   └── coco.names                  # COCO 80개 객체 클래스명 목록
└── media/                          # 업로드 이미지 저장소 (MEDIA_ROOT)
    └── images/                     # default_error.png 및 %Y/%m/%d/ 경로별 업로드 이미지
```

- `db.sqlite3`는 초기 정리에서 지웠다. `python manage.py migrate`로 다시 만든다.

---

## 4. 데이터 모델 및 직렬화 구성

### 4.1 `Post` 모델 ([blog/models.py](../PhotoBlogServer/blog/models.py))

| 필드명 | 타입 및 제약 조건 | 설명 |
| :--- | :--- | :--- |
| `author` | `ForeignKey('auth.User', on_delete=models.CASCADE)` | 작성자 (`auth.User` 외래키) |
| `title` | `CharField(max_length=200)` | 게시물 제목 |
| `text` | `TextField()` | 게시물 본문 |
| `created_date` | `DateTimeField(default=timezone.now)` | 생성 일시 |
| `published_date` | `DateTimeField(blank=True, null=True)` | 게시 일시 |
| `image` | `ImageField(upload_to='images/%Y/%m/%d/', default='images/default_error.png')` | 업로드 이미지 경로 (기본값: `images/default_error.png`) |
| `label` | `CharField(max_length=200, default='none')` | 서버 YOLOv5 ONNX 모델이 검출한 객체 라벨(콤마 구분 문자열) |

- `publish()` 메서드를 통해 `published_date`를 현재 시각으로 설정하고 저장할 수 있습니다.

### 4.2 `PostSerializer` ([blog/serializers.py](../PhotoBlogServer/blog/serializers.py))

- `ModelSerializer` 기반으로 다음 필드를 직렬화합니다:
  - `fields = ('id', 'author', 'title', 'text', 'created_date', 'published_date', 'image', 'label')`
  - `read_only_fields = ('label',)` — `label`은 클라이언트 입력을 받지 않고 서버 업로드 후처리에서 자동 생성됩니다.

---

## 5. 주요 기능 및 URL / API 엔드포인트

### 5.1 루트 및 인증 엔드포인트 ([mysite/urls.py](../PhotoBlogServer/mysite/urls.py))

| 경로 | 뷰 / 핸들러 | 기능 |
| :--- | :--- | :--- |
| `/admin/` | `admin.site.urls` | Django 관리자 페이지 (`Post` 모델 관리 가능) |
| `/api-token-auth/` | `rest_framework.authtoken.views.obtain_auth_token` | `username`, `password` 기반 인증 토큰(Token) 발급 (`POST`) |
| `/static/...`, `/media/...` | `django.conf.urls.static.static(...)` | 정적 파일(`staticfiles`) 및 업로드 미디어(`media/`) 서빙 |

### 5.2 웹 페이지 뷰 ([blog/urls.py](../PhotoBlogServer/blog/urls.py), [blog/views.py](../PhotoBlogServer/blog/views.py))

| 경로 | 이름 / 뷰 함수 | 기능 |
| :--- | :--- | :--- |
| `GET /` | `post_list` | `published_date <= timezone.now()` 조건의 게시물을 게시일 순으로 조회하여 `post_list.html` 렌더링 (제목, 게시일, 이미지 표시) |
| `GET /post/<int:pk>/` | `post_detail` | 단건 게시물의 제목, 본문, 게시일 상세 조회 (`post_detail.html`, 로그인 사용자에게 수정 아이콘 노출) |
| `GET, POST /post/new/` | `post_new` | `PostForm`(`title`, `text` 필드)으로 새 게시물 작성 후 저장 및 상세 페이지 이동 |
| `GET, POST /post/<int:pk>/edit/` | `post_edit` | 기존 게시물 수정 폼 렌더링 및 저장 처리 |
| `GET /js_test/` | `js_test` | 클라이언트 JavaScript 동작 테스트용 숫자 맞추기 게임(Number guessing game) 페이지 |

### 5.3 REST API (`IntruderImage` ViewSet)

`DefaultRouter`를 통해 `/api_root/Post/` 경로에 등록되어 있으며 `Post` 모델의 전체 CRUD를 제공합니다.

- **`GET /api_root/Post/`**: 전체 `Post` 목록을 JSON 배열로 반환
- **`POST /api_root/Post/` (`perform_create` 커스터마이징)**:
  1. `serializer.save()`로 게시물 및 업로드 이미지 저장
  2. `ImageOps.exif_transpose()`로 이미지 EXIF 회전 메타데이터 보정
  3. 가로/세로 최대 길이가 `MAX_FRAME` (`1280`px)을 초과하면 `image.thumbnail((1280, 1280))`로 축소 후 품질 `90`으로 재저장
  4. 서버 측 `detect_labels(image)`를 호출해 객체 라벨 집합을 추출하고, 알파벳순 정렬 후 콤마(`,`)로 연결하여 `post.label`에 저장
- **`PATCH /api_root/Post/<id>/`**: 제목(`title`), 본문(`text`) 등 부분 수정 처리
- **`DELETE /api_root/Post/<id>/`**: 지정 게시물 삭제 처리 (`204 No Content`)

### 5.4 서버 측 YOLOv5 ONNX 추론 및 카메라 프레임 검증 (`POST /frame/`)

모바일 클라이언트(`PhotoViewer`)가 게시물 수정/삭제 전 카메라로 촬영한 프레임이 게시물의 객체와 일치하는지 검증하는 핵심 기능입니다 ([blog/views.py](../PhotoBlogServer/blog/views.py#L59-L84)).

1. **모델 초기화**: 서버 로드 시 `PhotoBlogServer/yolov5/yolov5s.onnx`를 `cv2.dnn.readNetFromONNX()`로 메모리에 적재하고, `coco.names`에서 80개 클래스명을 읽음
2. **전처리 (`letterbox(image, size=640)`)**:
   - RGB 변환 후 긴 변을 `640`px에 맞춰 비율 유지 리사이징
   - `(640, 640)` 크기의 회색 배경(`(114, 114, 114)`) 중앙에 배치
3. **추론 (`detect_labels(image)`)**:
   - `cv2.dnn.blobFromImage(..., 1 / 255, (640, 640))` 생성 후 `yolo_net.forward()` 실행
   - 클래스 신뢰도(`out[:, 5:] * out[:, 4:5]`)의 최댓값이 `0.35`를 초과하는 검출 결과만 필터링하여 클래스명 집합(`set`) 반환 (검출이 없으면 `{'none'}` 반환)
4. **프레임 검증 엔드포인트 (`receive_frame`, `@csrf_exempt`)**:
   - 요청 파라미터로 `post_id` (`request.POST['post_id']`)와 `image` 파일(`request.FILES['image']`)을 수신
   - 해당 `Post`의 `label`이 `'none'`인 경우 검증 없이 즉시 `{"matched": true}` 반환
   - 그 외의 경우 전송된 프레임에서 `detect_labels()`로 라벨 집합을 추출하고, 저장된 `post.label.split(',')` 집합과의 교집합 존재 여부를 `{"matched": bool(...)}` JSON으로 반환

### 5.5 보조 소켓 서버 (초기 정리에서 삭제함)

- HTTP 패킷 캡처 실습용 `socket_server/` 폴더는 어느 파트도 쓰지 않아 초기 정리에서 지웠다.
