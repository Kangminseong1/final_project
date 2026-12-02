# PhotoBlogServer (서버 파트) 현재 구성

정리정돈 습관 게임의 서버다. 요구조건 S-1 ~ S-13과 계약 API A1 ~ A4, A6 ~ A10을 구현한 코드(`main`의 2차 반영 시점)를 설명한다. 설계 근거는 [PhotoBlogServer/DESIGN.md](../PhotoBlogServer/DESIGN.md)에 있다.

## 1. 역할

- **REST API**: 엣지의 감지 기록 게시(A2), 앱의 목록·상세·알림·미션 생성·완료 판정·요약·미션 취소(A3 ~ A10)
- **완료 판정**: 아이가 보낸 사진 한 장에서 YOLOv5 ONNX 모델로 종류별 개수를 세어 정리 대상과 비교한다. 서버의 객체 인식은 여기에만 쓴다
- **가정 단위 관리**: 모든 계정은 한 가정과 역할 하나를 가지며, 모든 처리는 요청한 계정의 가정 안에서 이뤄진다
- **운영자 화면**: 운영자 전용 서버 관리 화면(최소 화면)과 Django 관리자 페이지

## 2. 기술 스택과 설정

- Django `6.1.1`, Django REST Framework `3.18.1`, `rest_framework.authtoken` ([requirements.txt](../requirements.txt))
- `opencv-python-headless`(ONNX 추론, NMS), `numpy`, `pillow`(사진 열기, 레터박스)
- SQLite (`PhotoBlogServer/db.sqlite3`, git 추적 안 함. `migrate`로 만든다)
- [settings.py](../PhotoBlogServer/mysite/settings.py)
  - `REST_FRAMEWORK`: 인증은 `TokenAuthentication` 하나, 기본 권한 `IsAuthenticated`, 응답은 `JSONRenderer`만. 페이지 없이 배열로 응답
  - `TIME_ZONE = 'Asia/Seoul'`, `USE_TZ = True`
  - `ALLOWED_HOSTS`: `127.0.0.1`, `10.0.2.2`(에뮬레이터), `.pythonanywhere.com`
  - `DEBUG = True` (배포 때 끈다)

## 3. 폴더 구성

```text
PhotoBlogServer/
├── manage.py
├── mysite/                 settings.py, urls.py(admin, api-token-auth, blog), wsgi.py, asgi.py
├── blog/
│   ├── urls.py             서버 관리 화면 경로 + api_root/ → api/urls.py
│   ├── api/                [입구] REST API
│   │   ├── urls.py         A2 ~ A10 경로 (SimpleRouter)
│   │   ├── posts.py        A2 게시, A3 목록, A4 상세
│   │   ├── board.py        A6 알림, A9 요약
│   │   ├── missions.py     A7 생성, A8 완료, A10 취소
│   │   ├── serializers.py  PostSerializer
│   │   └── permissions.py  역할 권한
│   ├── web.py              [입구] 운영자 전용 서버 관리 화면
│   ├── admin.py            [입구] 관리자 페이지
│   ├── services/           [규칙]
│   │   ├── detections.py   감지 기록 덮어쓰기, 알림 판단
│   │   └── missions.py     미션 생성·완료·취소, 요약
│   ├── detection.py        [규칙] 판정 엔진 (사진 한 장의 종류별 개수)
│   ├── scope.py            [공통] 계정 → 가정·역할, 가정 범위 조회
│   ├── models.py           [데이터] Family, Profile, Post
│   ├── migrations/         0001 ~ 0005
│   ├── templates/blog/     base, post_list, post_detail
│   ├── static/css/blog.css
│   └── tests/              base, test_posts, test_board, test_missions, test_web (32개)
├── yolov5/                 yolov5s.onnx, coco.names (완료 판정용)
└── media/images/           업로드 사진 (default_error.png만 추적)
```

## 4. 데이터 모델 ([models.py](../PhotoBlogServer/blog/models.py))

| 모델 | 필드 | 설명 |
| :--- | :--- | :--- |
| `Family` | `name` | 가정 |
| `Profile` | `user`(1:1), `family`, `role` | 계정의 가정과 역할(`educator`·`child`·`edge`). `(family, role)` 유일 제약으로 가정마다 역할별 계정 하나 |
| `Post` | `author`, `title`, `text`, `created_date`, `published_date`, `image` | 기존 필드 |
| | `family` | 소속 가정. API 응답에는 내보내지 않는다 |
| | `status` | `detected`(감지) · `todo`(정리 필요) · `done`(정리 완료) |
| | `targets` | 정리 대상 `{종류명: 개수}` (JSON) |
| | `reward_points` | 완료 시 스탬프, 기본 1 |
| | `completed_date`, `completed_by` | 완료 시각, 완료한 계정 |

- 옛 `label` 필드와 `publish()`는 없앴다.
- `Post.NEWEST_FIRST`(`-published_date`, `-id`)가 API 목록과 서버 관리 화면의 공통 정렬 기준이다.
- 운영자 계정은 `Profile`이 없는 `superuser`다.

## 5. API ([api/](../PhotoBlogServer/blog/api/))

| API | 경로 | 권한 | 입구 → 규칙 | 동작 |
| :--- | :--- | :--- | :--- | :--- |
| A1 | `POST /api-token-auth/` | 없음 | DRF `obtain_auth_token` | 사용자별 토큰 발급 |
| A2 | `POST /api_root/Post/` | 엣지 | `PostViewSet.create` → `save_detection` | 가정의 `detected` Post가 있으면 덮어쓰고(200, 이전 사진 파일 삭제) 없으면 새로 만든다(201) |
| A3 | `GET /api_root/Post/?status=` | 교육자·아이 | `PostViewSet.list` → `posts_of` | 가정의 Post 목록, 최신순, `status`로 거름 |
| A4 | `GET /api_root/Post/<id>/` | 교육자·아이 | `PostViewSet.retrieve` | 가정 밖 번호는 404 |
| A6 | `GET /api_root/alert/` | 교육자 | `board.alert` → `current_alert` | `detected` 합계 3 이상이고 `todo`가 없으면 알림 1건, 아니면 `[]` |
| A7 | `POST /api_root/mission/` | 교육자 | `missions.mission_create` → `create_mission` | 가정의 `detected` Post를 `todo`로 바꾼다(201) |
| A8 | `POST /api_root/Post/<id>/complete/` | 아이 | `missions.mission_complete` → `complete_mission` | 사진 한 장을 판정. 모든 종류가 목표 개수 이상이면 `done`, 완료 시각·완료자 기록 |
| A9 | `GET /api_root/summary/` | 교육자·아이 | `board.summary` → `summary_of` | `todo_count`, `today_stamps`, `total_stamps`, `role` |
| A10 | `POST /api_root/Post/<id>/cancel/` | 교육자 | `missions.mission_cancel` → `cancel_mission` | `detected`가 없으면 미션을 `detected`로 되돌리고, 있으면 미션(과 사진)을 지운다. 남은 `detected` Post를 돌려준다 |

- 토큰이 없으면 401, 역할이 맞지 않거나 가정이 없는 계정이면 403이다.
- `PATCH`·`PUT`·`DELETE /api_root/Post/<id>/`는 만들지 않아 405다. `/frame/`과 `/api_root/` 목차 화면은 없다.
- 업로드 사진(`/media/...`)은 인증 없이 제공한다.

## 6. 판정 엔진 ([detection.py](../PhotoBlogServer/blog/detection.py))

1. 사진을 RGB로 바꿔 긴 변 640에 맞춘 뒤 회색(114) 640×640 캔버스 가운데에 놓는다(레터박스).
2. `yolov5s.onnx`를 `cv2.dnn`으로 추론한다. 출력은 후보 박스 25200개다.
3. objectness 0.25 이하를 먼저 거르고, 클래스 신뢰도(objectness × 클래스 확률) 0.25 초과만 남긴다.
4. 종류별 NMS(IoU 0.45, `NMSBoxesBatched`)로 겹친 박스를 정리한다.
5. 남은 박스의 클래스명을 `Counter`로 센다.

- 기준값(신뢰도 0.25, IoU 0.45)은 엣지 YOLOv5 기본값과 같다.
- 모듈은 `complete_mission()` 안에서 불러오므로, 모델은 서버를 켠 뒤 첫 A8 때 한 번 적재된다.
- 판정 사진은 디스크에 저장하지 않는다.

## 7. 서버 관리 화면과 관리자 페이지

- **서버 관리 화면** ([web.py](../PhotoBlogServer/blog/web.py)): `/`(목록), `/post/<id>/`(상세). `staff_member_required`라 운영자만 들어오고, 로그인은 관리자 페이지 것을 쓴다. 모든 가정의 기록을 가정·상태·정리 대상과 함께 보여 준다. 화면 구성은 아직 정하지 않았고 지금은 최소 화면이다.
- **관리자 페이지** ([admin.py](../PhotoBlogServer/blog/admin.py)): 가정 추가 화면에서 계정 세 개와 역할을 한 번에 지정한다. 사용자 목록에 가정·역할 열, 게시물 목록에 가정·상태·정리 대상 열과 가정·상태 필터가 있다. 기록을 고치거나 지우는 곳은 여기뿐이다.
- 웹 글 작성·수정 화면, `js_test` 페이지, `socket_server/`는 없앴다.

## 8. 실행과 확인

```powershell
..\venv\Scripts\activate
python manage.py migrate
python manage.py createsuperuser
python manage.py runserver
python manage.py test blog
```

- `PhotoBlogServer/`에서 실행한다. 가상환경은 루트의 `venv`다.
- 테스트 32개는 역할 권한, 가정 분리, 덮어쓰기, 알림 조건, 미션 생성·취소, 운영자 화면을 다룬다. 실제 사진이 필요한 A8 판정은 수동으로 확인한다.
