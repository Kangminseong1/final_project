# Client_System 세부 설계 — 정리정돈 습관 게임 Android 앱

이 문서는 앱 파트(`Client_System/`)를 어떻게 만들지 정한다. 무엇을 만들지는 [idea4_requirements.md](../docs/idea4_requirements.md)의 C-1 ~ C-8과 4장, 파트 사이의 약속은 루트 [CLAUDE.md](../CLAUDE.md)의 인터페이스 계약(앱은 A1, A3, A4, A6 ~ A10을 부른다)을 따른다. 이 문서가 그 둘과 다르면 그 둘이 맞다.

- 앱은 프레임을 보내고 A8 응답을 표시하기만 한다. 일치 여부를 앱에서 계산하지 않는다.
- 아이는 미션을 보고 사진으로 인증하기만 한다(고정된 결정 7). 앱에는 글을 쓰거나 게시물을 고치는 화면이 없다.
- 가정마다 엣지 카메라는 한 대다(고정된 결정 9). 앱에는 구역 구분이 없고, 알림은 많아야 1건이다.
- 서버는 여러 가정을 나눠 관리하지만(고정된 결정 10) 가정 범위는 토큰으로 서버가 정한다. 앱에는 가정을 다루는 화면·필드·요청이 없다.
- **화면 구성도(확정)**: [정리정돈 앱 화면 구성도](https://claude.ai/artifact/L8eDxrN6NLbptsVSVTJpH9) — 디자인 캔버스에 교육자 페이지(로그인, 기기 알림, 미션 보드+알림 카드, 미션 상세 할 일·완료)와 아이 페이지(로그인, 미션 보드, 미션 상세, 인증 카메라 부족·일치, 완료 탭)를 나눠 휴대폰 크기(390×844)로 그렸다. 화면 사이 링크로 흐름을 눌러 볼 수 있다. 앱 화면의 배치·색·글자 크기·문구는 이 구성도를 따른다(1장, 10.3). 원본은 `design/project/`에 화면마다 `.dc.html` 한 개와 배치 정보 `canvas.json`으로 저장해 두었다(캔버스 편집기의 런타임 `support.js`를 쓰므로 브라우저에서 바로 열리지는 않는다).
- **UI 흐름도**: [정리정돈 앱 UI 흐름도](https://claude.ai/artifact/JsWULP2Pbkz1QSYxHWeSVc) (원본 `ui_flow.html`) — 다섯 화면과 앱 밖 진입(앱 실행·푸시 알림·`AlertService`), 이동마다 부르는 API, `role`에 따른 교육자·아이 분기를 그리고, 시나리오 A~D와 진입·로그아웃을 골라 흐름과 화면 와이어프레임을 강조해 볼 수 있게 했다.
- 예외 처리(네트워크 실패, 재시도, 권한 거부, 토큰 만료)는 설계하지 않는다. 응답 코드가 기대와 다르면 지금 코드처럼 토스트 한 줄로 코드만 보여준다.

## 0. 이 문서에서 정한 것 요약

| 항목 | 결정 |
| :--- | :--- |
| 화면 | Activity 4개 + 보드 안의 알림 카드: `LoginActivity`(신규), `MainActivity`, `DetailActivity`, `CameraActivity`. `PostActivity`, `EditActivity`는 삭제 |
| 네트워크 | `HttpURLConnection` + `org.json`은 유지. `AsyncTask`는 걷어내고 `ApiClient`(동기 요청, 토큰 자동 첨부) + `Background`(스레드 풀 → 메인 스레드 콜백)로 바꾼다 |
| 토큰 | `SharedPreferences`에 저장(`Session`). 앱을 다시 켜면 저장된 토큰으로 바로 미션 보드로 간다 |
| 로그아웃 | 미션 보드 상단 버튼. 알림 서비스를 멈추고 띄운 알림을 지운 뒤, 저장한 토큰·역할(`role`)을 지우고 로그인 화면으로 간다 |
| 교육자·아이 분기 | A9의 `role`(`educator`/`child`). 교육자는 알림 서비스·알림 카드와 `todo` 미션의 "미션 취소", 아이는 `todo` 미션의 "정리 완료 인증". 아이 계정에서는 서비스가 돌지 않는다 |
| 기존 수정·삭제 | 삭제 버튼은 교육자의 "미션 취소"(확인 창 → A10)로 바꾼다. 수정, 수동 게시는 없앤다 |
| 알림 조회 | 포그라운드 서비스 `AlertService`(유형 `specialUse`)가 30초마다 A6. 교육자로 확인될 때 시작하고 로그아웃하면 멈추며, 앱 화면을 닫아도 계속 돈다. 재부팅 뒤에는 앱을 한 번 열면 다시 시작. 응답은 `[]` 또는 1건. 새 알림 = 직전 조회에는 알림이 없었고 이번에는 있음(`post_id`로 판단하지 않는다) |
| 서비스 ↔ 보드 | 조회는 서비스만 한다. 결과는 공유 객체 `AlertState`에 두고, 보드는 `onResume`에서 그 값으로 카드를 그리며 리스너로 갱신을 받는다 |
| 알림 카드 | 보드 상단에 카드 한 장을 고정으로 두고, 알림이 있으면 보이고 없으면 숨긴다 |
| Android 알림 | 푸시 알림: 채널 `clutter_alert`("정리 알림"), 고정 ID 하나로 덮어쓰기, 문구 "물건 3개가 쌓였어요", 누르면 보드가 열림. 상시 알림: 채널 `alert_service`, "정리 알림을 받는 중이에요" |
| 요약 배너 | A9로 "남은 미션 N건 · 오늘 스탬프 N개 · 누적 N개" (`todo_count`, `today_stamps`, `total_stamps`) |
| 종류명 | 화면 문구(정리 대상, 카메라 결과 표시)는 계약의 기본 12종을 한글로 바꿔 보여준다. 그 밖의 종류는 영문 그대로. 제목(`title`)은 서버 값 그대로 |
| 인증 카메라 | 후면 카메라 + "찍기"(셔터) 버튼. 누를 때 미리보기 한 장(긴 변 640px JPEG)을 A8로 보낸다. 자동 반복 전송은 없다. 결과 표시 "책 1/2, 컵 1/1" |
| 목록 갱신 | 별도 상태 저장 없이 `MainActivity.onResume`, 탭 전환, 미션 생성 직후에 A9와 A3를 다시 부른다. 썸네일은 절반 크기로 디코딩하고 URL별로 메모리에 보관해 다시 받지 않는다 |
| 정리·보안 | 자동 백업을 꺼 토큰이 기기 밖에 복사되지 않게 하고, 평문 HTTP는 에뮬레이터 로컬(`10.0.2.2`)만 허용한다. 쓰지 않는 의존성·템플릿 파일은 지운다(7장, 11장) |

---

## 1. 화면별 구성

요구조건 4.1의 다섯 화면이다. 화면마다 구성 요소를 표로 적고, 동작은 표 아래에 적는다. 화면 모양은 [정리정돈 앱 화면 구성도](https://claude.ai/artifact/L8eDxrN6NLbptsVSVTJpH9)(교육자 5화면, 아이 6화면)를 따른다. 화면 이동은 [정리정돈 앱 UI 흐름도](https://claude.ai/artifact/JsWULP2Pbkz1QSYxHWeSVc)에서 볼 수 있다.

### 1.0 공통 모양

화면 구성도의 값을 `res/values`에 모았다. 화면은 밝은 테마 하나(`Theme.Material3.Light.NoActionBar`)로 그리고, 인증 카메라만 어두운 바탕(`Theme.PhotoViewer.Camera`)이다. 상태 표시줄과 겹치지 않도록 각 화면의 바깥 `FrameLayout`에 `fitsSystemWindows`를 둔다.

| 항목 | 값 | 리소스 |
| :--- | :--- | :--- |
| 바탕 · 카드 · 글자 | `#F4F6F8` · `#FFFFFF` · `#1B2430`, 보조 글자 `#48535F`, 테두리 `#C9D2DC` | `colors.xml` `ground`·`surface`·`ink`·`ink_muted`·`line` |
| 역할 색 | 교육자 파랑 `#2A55C9`(알림 카드 테두리, "미션 생성", "미션 취소"), 아이 분홍 `#B8327C`("정리 완료 인증", 스탬프 대화상자) | `educator`, `child` |
| 상태 배지 | "정리 필요" 글자 `#8A520A`·바탕 `#FBEDD6`, "정리 완료" `#1F6B3F`·`#DDF2E4`, "감지 기록" `#48535F`·`#E3E8EE`. 굵은 13sp, 모서리 6dp | `badge_*`, `bg_badge_*.xml`, `Labels.bindBadge` |
| 간격 · 모서리 | 화면 옆 16dp, 위 24dp, 보드 줄 사이 12dp, 상세 줄 사이 14dp. 입력창·배너 10dp, 카드·큰 버튼 12dp, 사진 8dp(상세 12dp) | `dimens.xml` |
| 글자 크기 | 로그인 제목 26, 상세 제목 24, 카메라 결과 26, 정리 대상 18, 카드 제목 17, 본문 15, 라벨 14, 작은 글자 13 (sp) | `dimens.xml` `text_*` |
| 버튼 | 흰 바탕 회색 테두리(새로고침·로그아웃·검색·닫기), 짙은 바탕(로그인), 파랑 바탕(미션 생성·취소하기), 흰 바탕 파랑 테두리(미션 취소), 분홍 바탕(정리 완료 인증·확인), 흰 고리(셔터). 높이 44dp 이상 | `themes.xml` `Stamp.Button.*` |
| 사진 자리 | 사진이 오기 전에는 회색 바탕에 점선 테두리 | `bg_photo.xml`, `bg_photo_large.xml` |

### 1.1 로그인 (`LoginActivity`, 신규) — C-1

위에서 아래 순서다. 옆 여백 28dp, 위 여백 96dp.

| 요소 | 뷰 | 내용 |
| :--- | :--- | :--- |
| 로고 | `TextView` (`bg_logo`) | 64dp 짙은 사각형(모서리 16dp)에 흰 "정" |
| 앱 이름 | `TextView` | "정리정돈 스탬프", 26sp 굵게 |
| 안내 | `TextView` | "교육자와 아이가 같은 앱으로 로그인합니다", 14sp 보조 글자 |
| 아이디 | 라벨 `TextView` + `EditText editUsername` | 라벨 14sp, 입력창 48dp(`Stamp.Input`) |
| 비밀번호 | 라벨 `TextView` + `EditText editPassword` | `inputType="textPassword"` |
| 로그인 버튼 | `Button btnLogin` (`Stamp.Button.Dark`) | 짙은 바탕 52dp, 누르면 A1 |

- 앱의 LAUNCHER다. `onCreate`에서 `Session`에 토큰이 있으면 화면을 그리지 않고 바로 `MainActivity`로 가고 자신은 `finish()`한다.
- 로그인 버튼 → A1(폼 `username`, `password`) → 200이면 `token`을 `Session`에 저장 → `MainActivity` 시작 → `finish()`.
- 역할은 여기서 묻지 않는다. 미션 보드가 A9의 `role`로 받는다(2.2).
- 로그아웃으로 돌아왔을 때는 입력창이 비어 있는 새 화면이다(3.3).

### 1.2 미션 보드 (`MainActivity`) — C-1, C-2, C-3, C-4, C-5, C-6

위에서 아래 순서다. ⓪ ~ ④는 고정되고 ⑤만 스크롤한다.

| 번호 | 요소 | 뷰 | 보이는 내용 | 보이는 조건 | 요구조건 |
| :--- | :--- | :--- | :--- | :--- | :--- |
| ⓪ | 상단 버튼 줄 | `Button` 2개 (`Stamp.Button.Outline`) | 양 끝에 "새로고침", "로그아웃" | 항상 | C-1 |
| ① | 요약 배너 | `TextView textSummary` (`bg_banner`) | 흰 바탕 15sp "남은 미션 1건 · 오늘 스탬프 0개 · 누적 0개" | 항상 | C-6 |
| ② | 알림 카드 | `MaterialCardView alertCard` | 파랑 2dp 테두리. 사진 96×72dp, "물건 3개가 쌓였어요"(16sp 굵게), 정리 대상, 감지 시각, 아래에 파랑 "미션 생성" 버튼(1.3) | 교육자이고 알림이 있을 때 | C-2, C-3 |
| ③ | 탭 | `TabLayout tabStatus` (`Stamp.Tabs`) | `할 일` / `완료`, 선택된 탭에 짙은 3dp 밑줄, 아래 1dp 구분선 | 항상 | C-4 |
| ④ | 검색창 | `EditText searchText` + `Button` | 44dp 입력창 "제목 검색", 오른쪽 "검색" | 항상 | C-5 |
| ⑤ | 미션 카드 목록 | `RecyclerView`, 항목 `item_image.xml` | 흰 카드(테두리, 모서리 12dp)에 썸네일 150dp, 제목 17sp 굵게(예: `book 2, cup 1`), 상태 배지와 날짜 | 항상 | C-4 |

- **알림 카드의 표시**: 교육자이고 서비스가 받은 마지막 A6 응답에 알림이 있을 때만 `VISIBLE`이다(4.4).
- **상단 버튼 줄**: 지금의 "동기화" / "새로운 이미지 게시" 줄을 그대로 쓴다. 왼쪽은 이름만 "새로고침"으로 바꾸고, 오른쪽 자리에 "로그아웃"을 둔다. 로그아웃 동작은 3.3.
- **요약 배너**: A9 응답으로 `"남은 미션 %d건 · 오늘 스탬프 %d개 · 누적 %d개"`(`todo_count`, `today_stamps`, `total_stamps`). 교육자와 아이 모두 같은 문구다.
- **알림 카드**: 알림은 많아야 1건이므로 `activity_main.xml`에 카드 한 장(`MaterialCardView alertCard`)을 처음부터 넣어 두고 내용만 채운다. 목록이나 동적 추가는 쓰지 않는다. 카드 구성은 1.3.
- **탭**: `com.google.android.material.tabs.TabLayout`(이미 의존성에 있는 `material`). `할 일` = A3 `?status=todo`, `완료` = A3 `?status=done`. `detected`(감지 기록)는 미션 보드에 보이지 않는다. 감지 기록은 교육자에게 알림 카드로만 보인다.
- **검색**: 지금처럼 현재 탭에서 받아 둔 목록을 메모리에서 `title`에 검색어가 포함되는지(대소문자 무시)로 거른다. 탭을 바꾸면 검색어는 유지하고 새 목록에 다시 적용한다.
- **상태 배지**: `todo` → "정리 필요"(옅은 주황 바탕에 짙은 주황 글자), `done` → "정리 완료"(옅은 초록 바탕에 짙은 초록 글자), `detected` → "감지 기록"(회색, 보드에는 나오지 않지만 매핑은 둔다). 글자색과 바탕은 `Labels.bindBadge`가 넣는다(1.0).
- 카드를 누르면 `DetailActivity`를 `id`만 넘겨 연다.
- **목록 어댑터**: `ImageAdapter`와 `LinearLayoutManager`는 `onCreate`에서 한 번만 만든다. 목록을 새로 받거나 검색어를 바꾸면 어댑터의 리스트만 바꾸고 `notifyDataSetChanged()`를 부른다.
- **썸네일**: 목록 사진은 `inSampleSize = 2`로 줄여 디코딩한다(엣지 사진은 가로 640px 이하라 약 320px, 카드의 썸네일 높이 150dp에 충분하다). 받은 썸네일은 `MainActivity`의 `Map<String, Bitmap>`(키는 사진 URL)에 두고, 다시 불러올 때 이미 있는 URL은 받지 않는다. `todo`·`done` 미션의 사진은 바뀌지 않기 때문이다(덮어쓰기는 보드에 나오지 않는 `detected`에만 있다). 캐시는 화면과 함께 사라지고 로그아웃하면 비워진다.
- 상태 줄 `textView`("이미지 로드 성공!")와 "Download" 토스트, 쓰지 않는 권한 상수는 없앤다. 요약 배너와 목록이 대신한다.
- **새로고침 시점**: `onResume`(처음 진입, 상세에서 돌아올 때, 알림을 눌러 돌아올 때), 탭 전환, 새로고침 버튼, 미션 생성 직후. 매번 A9 → 요약 배너, A3(현재 탭) → 목록을 부른다.
- 교육자이면 `onResume`에서 서비스가 가진 마지막 알림으로 카드를 바로 그리고, 서비스에 "지금 조회"를 요청한다(4.4). 보드가 A6을 직접 부르지는 않는다.

### 1.3 알림 카드 (미션 보드 상단, 교육자) — C-2, C-3

보드 상단의 카드 한 장(`alertCard`)이 서비스가 받은 A6 응답의 알림 한 건이다(4.4).

| 요소 | 내용 |
| :--- | :--- |
| 사진 | 알림의 `image` (가로 96dp 썸네일, `centerCrop`) |
| 제목 줄 | `"물건 %d개가 쌓였어요"` (`total`) — Android 알림과 같은 문구 |
| 정리 대상 | `targets`를 한글 종류명으로 `"책 2개, 컵 1개"` (5.2) |
| 감지 시각 | `detected_date`를 `"MM-dd HH:mm 감지"` (5.3) |
| 버튼 | "미션 생성" |

- "미션 생성" → A7(요청 내용 없음) → 201이면
  1. 알림 카드를 숨기고, 푸시 알림을 지우고(`cancel(ALERT_NOTIFICATION_ID)`), `AlertState.clear()`를 부른다(4.4). 이후 미션을 취소해 알림이 다시 생기면 새 알림으로 알리게 된다.
  2. 토스트 "미션을 만들었어요".
  3. `할 일` 탭을 선택하고 A9, A3(`todo`)를 다시 부른다 → 요약 배너의 남은 미션 수가 늘고 새 미션 카드가 보인다.
- 미션이 진행 중이면 서버가 A6에서 알림을 돌려주지 않으므로(계약의 알림 규칙), 다음 조회에서도 카드는 숨겨진 채로 있다.

### 1.4 미션 상세 (`DetailActivity`) — C-7

위에서 아래 순서다. 화면 전체가 `ScrollView`다.

| 순서 | 요소 | 뷰 | 보이는 내용 | 보이는 조건 |
| :--- | :--- | :--- | :--- | :--- |
| 1 | 사진 | `ShapeableImageView imageDetail` | 높이 240dp, 모서리 12dp, 미션 사진(원본 크기로 디코딩) | 항상 |
| 2 | 제목 | `TextView` | `title`(예: `book 2, cup 1`), 24sp 굵게 | 항상 |
| 3 | 상태 배지 · 날짜 | `TextView` 2개 | 14sp 배지 "정리 필요" 또는 "정리 완료", `published_date` | 항상 |
| 4 | 완료 시각 | `TextView textCompleted` | 초록 14sp "완료 11-16 10:40" | `done` |
| 5 | 정리 대상 | 흰 상자 안 라벨 + `TextView textTargets` | 13sp "정리 대상" 아래 18sp 굵게 "책 2개, 컵 1개" | 항상 |
| 6 | "정리 완료 인증" | `MaterialButton btnVerify` (`Stamp.Button.Child`) | 화면 아래쪽, 분홍 56dp, 카메라 아이콘. 누르면 인증 카메라 | `todo`이고 아이 |
| 7 | "미션 취소" | `MaterialButton btnCancel` (`Stamp.Button.EducatorOutline`) | 화면 아래쪽, 흰 바탕 파랑 테두리 52dp. 누르면 확인 창 → A10 | `todo`이고 교육자 |

- `Intent`로는 `id`만 받고, `onCreate`와 카메라에서 돌아올 때 A4로 Post를 다시 받아 전부 그린다. 인증 뒤 바뀐 상태가 서버 값 그대로 바로 보인다.
- **정리 대상**: `targets`를 한글 종류명으로 `"책 2개, 컵 1개"`.
- **상태**: 목록과 같은 배지 문구. `done`이면 그 아래에 완료 시각(`completed_date`)을 한 줄 붙여 "완료 상태"를 보여준다(시나리오 C-2).
- **본문(`text`)은 보여주지 않는다.** `text`는 엣지가 쓴 감지 설명이고, 4.1의 상세 구성 요소에 들어 있지 않다.
- **버튼**: `todo` 미션에서만, 계정에 따라 둘 중 하나가 보인다. `done` 미션에는 버튼이 없다.
  - "정리 완료 인증"(아이, `role == child`) → `CameraActivity`(`id`, `reward_points`, `targets`를 넘김).
  - "미션 취소"(교육자, `role == educator`) → 확인 창(`dialog_cancel.xml`: 흰 상자에 굵은 17sp "이 미션을 취소할까요? 스탬프는 주지 않아요", 오른쪽 아래 "닫기"·파랑 "취소하기") → A10 `POST /api_root/Post/<id>/cancel/`(내용 없음) → 200이면 토스트 "미션을 취소했어요" → `finish()`로 미션 보드에 돌아간다. 보드의 `onResume`이 A9·A3를 다시 부르고 서비스에 "지금 조회"를 요청해, 미션이 `할 일`에서 빠지고 남은 미션 수가 줄며 알림 카드가 다시 나타날 수 있다(1.2, 4.4).
- **기존 기능의 처리**(요구조건 3.8): 기존 "삭제" 버튼과 확인 창 자리를 "미션 취소"가 그대로 쓴다. 다만 카메라 게이트(`verifyDelete`)는 거치지 않고, `DeletePost`(`DELETE` 요청)는 A10 호출로 바뀐다. "수정" 버튼, `verifyEdit`, `EditActivity` 호출은 없앤다.
- 카메라가 `RESULT_OK`로 돌아오면 A4를 다시 부른다. 미션 보드는 자기 `onResume`에서 다시 불러오므로 상세가 결과 코드를 넘길 필요는 없다.

### 1.5 인증 카메라 (`CameraActivity`) — C-8

| 위치 | 요소 | 뷰 | 보이는 내용 |
| :--- | :--- | :--- | :--- |
| 화면 전체 | 미리보기 | `PreviewView` | 후면 카메라. 바탕과 상태 표시줄은 어두운 색 `#20262E` |
| 위 첫 줄 | 결과 표시 | `TextView statusText` | 반투명 검정 띠에 흰 26sp 굵게. 정리 대상 또는 "책 2/2, 컵 0/1" |
| 위 둘째 줄 | 안내 문구 | `TextView hintText` | 15sp. 찍기 안내, "확인하는 중…", "모두 한 화면에 담고 다시 찍어 보세요", 일치하면 "확인했어요" |
| 아래 가운데 | 셔터 | `MaterialButton btnShutter` (`Stamp.Button.Shutter`) | 72dp 흰 4dp 고리에 "찍기". 꺼지면 회색 고리(`color/shutter_ring.xml`) |
| 화면 위에 띄움 | 스탬프 획득 알림 | 대화상자 `dialog_stamp.xml` | 분홍 고리 안 체크 아이콘, 20sp 굵게 "정리 완료!" / "스탬프 1개를 받았어요", 분홍 "확인" |

- `CameraSelector.DEFAULT_BACK_CAMERA`로 바꾼다. 카메라 권한 요청은 지금 코드 그대로 둔다. 미리보기는 화면이 열려 있는 동안 계속 살아 있다.
- **자동 전송은 없다.** 지금 코드의 `Handler` 반복 예약(`sendFrame` `Runnable`, `onResume`/`onPause`의 예약·해제, `INTERVAL_MS`, `sentCount`)을 모두 없앤다. 서버로 가는 요청은 셔터를 누를 때 한 번뿐이다.
- **셔터 버튼**: 카메라가 준비되기 전과 요청이 진행 중일 때는 비활성화한다. 한 번에 한 장만 서버에 가게 하려는 것이다.
- **한 장 만들기**: 셔터를 누른 순간 `previewView.getBitmap()`으로 미리보기 화면을 그대로 가져온다. 아이가 보고 있는 화면이 곧 판정받는 사진이 되도록 `ImageCapture`를 따로 두지 않는다.
  - 크기: 긴 변을 640px로 줄인다(비율 유지). 서버의 YOLOv5 입력 크기가 640이라 더 크게 보내도 판정에 이득이 없고, 지금의 가로 480px보다 작은 물건이 덜 뭉개진다.
  - 형식: JPEG 품질 85. 파일 이름 `photo.jpg`.
- **전송**: A8 `POST /api_root/Post/<id>/complete/`, multipart 필드는 `image` 하나. 기존의 `post_id` 필드는 경로로 옮겨졌으므로 보내지 않는다. 토큰을 붙인다(지금은 안 붙임).
- **결과 표시**
  - 처음 열 때: `statusText` "정리 대상: 책 2개, 컵 1개"(상세에서 넘겨받은 `targets`), `hintText` "한 화면에 모두 담고 찍기를 눌러 주세요".
  - 전송 중: `hintText` "확인하는 중…", 셔터 비활성화.
  - `matched == false`: `statusText`에 응답의 `targets` 키를 알파벳순으로 돌며 `"<한글 종류명> <detected>/<target>"`을 `", "`로 이어 쓴다. 예: `book`·`cup` → "책 2/2, 컵 0/1". 숫자는 응답 값을 그대로 쓰고 앱이 비교하지 않는다. `hintText`는 "모두 한 화면에 담고 다시 찍어 보세요", 셔터를 다시 켠다. 카메라는 열린 채로 둔다.
- **일치**: `matched == true`이면
  1. `statusText`를 응답 기준으로 갱신한다(예: "책 2/2, 컵 1/1"). 셔터는 꺼진 채로 둔다.
  2. `hintText`를 "확인했어요"로 바꾸고, 취소할 수 없는 스탬프 대화상자(`dialog_stamp.xml`)로 "정리 완료! 스탬프 %d개를 받았어요"를 띄운다. 개수는 상세에서 넘겨받은 `reward_points`(A8 응답에는 없으므로).
  3. "확인" → `setResult(RESULT_OK)` → `finish()` → 상세가 A4를 다시 불러 "정리 완료"로 바뀐다.
- 사용자가 뒤로 가기로 나가면 아무 결과 없이 닫힌다(미션은 `todo` 그대로). 셔터를 한 번도 누르지 않았다면 아무것도 전송되지 않았다(요구조건 6장 4번).
- 상세는 카메라에 `id`, `reward_points`, `targets`(JSON 문자열)를 넘긴다.

---

## 2. 화면 전환과 교육자·아이 분기

### 2.1 화면 전환

전환마다 출발 화면, 계기, 부르는 API, 도착 화면을 적는다. 그림으로는 [정리정돈 앱 UI 흐름도](https://claude.ai/artifact/JsWULP2Pbkz1QSYxHWeSVc)의 흐름도에서 볼 수 있다.

| 번호 | 출발 | 계기 | 누가 | API | 도착 · 결과 |
| :--- | :--- | :--- | :--- | :--- | :--- |
| 1 | 앱 실행 | 저장된 토큰이 있음 | 공통 | — | `LoginActivity`가 화면을 그리지 않고 `MainActivity`로 넘긴 뒤 `finish()` |
| 2 | 앱 실행 | 저장된 토큰이 없음 | 공통 | — | `LoginActivity` |
| 3 | 로그인 | "로그인" | 공통 | A1 | 토큰 저장 → `MainActivity`, 로그인 화면은 `finish()` |
| 4 | 미션 보드 | 화면에 들어옴(`onResume`) | 공통 | A9, A3 | 같은 화면. 요약 배너·현재 탭 목록을 다시 그리고 `role`로 분기(2.2). 교육자면 `AlertService` 시작과 지금 조회 요청 |
| 5 | 미션 보드 | "로그아웃" | 공통 | — | 서비스 멈춤·알림 삭제·토큰 삭제 → `LoginActivity`(작업 스택 비움, 3.3) |
| 6 | 미션 보드 | 알림 카드의 "미션 생성" | 교육자 | A7, A9, A3 | 같은 화면. 카드가 닫히고 `할 일` 탭으로 바뀌어 새 미션이 보인다(1.3) |
| 7 | 미션 보드 | 미션 카드를 누름 | 공통 | A4 | `DetailActivity`(`id`만 넘김) |
| 8 | 미션 상세 | "미션 취소" → 확인 창 "취소하기" | 교육자 | A10 | `finish()` → 미션 보드(4번으로 다시 그림) |
| 9 | 미션 상세 | "정리 완료 인증" | 아이 | — | `CameraActivity`(`id`, `reward_points`, `targets`를 넘김) |
| 10 | 인증 카메라 | "찍기", 부족 | 아이 | A8 | 같은 화면. "책 2/2, 컵 0/1"을 보이고 다시 찍을 수 있다 |
| 11 | 인증 카메라 | "찍기", 일치 | 아이 | A8 | 스탬프 대화상자 → "확인" → `RESULT_OK`로 닫힘 → 미션 상세가 A4로 다시 그림 |
| 12 | 미션 상세 | 뒤로 가기 | 공통 | — | 미션 보드(4번으로 다시 그림, 완료한 미션은 `완료` 탭에 보인다) |
| 13 | 인증 카메라 | 뒤로 가기 | 아이 | — | 미션 상세. 결과 없이 닫혀 미션은 `todo` 그대로 |

앱 화면 밖에서 일어나는 전환은 따로 적는다.

| 번호 | 출발 | 계기 | 누가 | API | 도착 · 결과 |
| :--- | :--- | :--- | :--- | :--- | :--- |
| 14 | `AlertService` | 30초마다, 또는 보드의 지금 조회 요청 | 교육자 | A6 | 알림이 "없음 → 있음"이면 푸시 알림(4.2). 앱 화면이 닫혀 있어도 돈다 |
| 15 | 푸시 알림 | 누름 | 교육자 | — | `MainActivity`(인텐트 플래그 `NEW_TASK \| CLEAR_TOP \| SINGLE_TOP`). 닫혀 있으면 새로 열고 떠 있으면 앞으로 가져온다. 이어서 4번으로 다시 그리고, 카드는 `AlertState`의 마지막 알림으로 바로 그린다(4.4) |

- 번호는 이 절 안에서만 쓰는 전환 번호다(요구조건 7장의 현장 테스트 T1~T13과는 다르다).
- 지금의 `registerForActivityResult` 구조는 상세 ↔ 카메라 사이(9번, 11번)에서만 쓴다. 보드 ↔ 상세는 `onResume` 재조회(4번)로 대신하므로 `openDetail` 런처는 일반 `startActivity`로 바꾼다.

### 2.2 교육자·아이 분기

- 기준은 A9의 `role` 하나다(C-1). `MainActivity.onResume`의 A9 응답에서 `Session.setRole(role)`로 저장하고, 화면들은 `Session.isEducator()`를 읽는다. 교육자 계정은 더 이상 Django의 `is_staff`가 아니다.
- 서버도 역할별로 API를 막는다(A6·A7·A10은 교육자만, A8은 아이만, 그 밖의 역할은 403). 앱의 버튼 분기는 이와 같으므로, 앱은 자기 역할에 허용된 API만 부른다.
- 가정 구분은 서버가 토큰의 가정으로 처리한다. 앱은 가정을 보내거나 받지 않고, 화면에도 가정을 표시하지 않는다(고정된 결정 10).
- 로그인 직후 첫 A9 응답이 오기 전까지는 아이 화면으로 그린다(알림 카드 숨김). 응답이 오면 분기를 적용한다.

| 기능 | 교육자 (`role == educator`) | 아이 (`role == child`) |
| :--- | :--- | :--- |
| 요약 배너, 새로고침, 로그아웃 | 표시 | 표시 |
| `AlertService`(A6 조회) · 푸시 알림 · 알림 카드 | A9로 확인될 때 시작, 앱을 닫아도 계속 | 시작하지 않음(돌고 있으면 멈춤) |
| 알림 표시 권한 요청 | 처음 교육자로 확인될 때 1회, 서비스 시작 전 | 요청하지 않음 |
| `할 일` / `완료` 탭, 검색, 미션 상세 보기 | 사용 | 사용 |
| "정리 완료 인증" (todo) | 숨김 | 표시 |
| "미션 취소" (todo, A10) | 표시 | 숨김 |
| `done` 미션의 버튼 | 없음 | 없음 |

---

## 3. 로그인과 토큰 관리 — C-1

### 3.1 저장

- 새 클래스 `Session`이 `SharedPreferences("session", MODE_PRIVATE)`를 감싼다.

| 메서드 | 키 | 설명 |
| :--- | :--- | :--- |
| `getToken()` / `setToken(String)` | `token` | A1로 받은 토큰. 없으면 `null` |
| `getRole()` / `setRole(String)` | `role` | 마지막 A9 응답의 `role`(`educator` 또는 `child`). 없으면 `null` |
| `isEducator()` | — | `"educator".equals(getRole())`. 역할을 모르는 동안(`null`)은 `false`라 교육자 전용 요소가 보이지 않는다 |
| `clear()` | 둘 다 | 로그아웃 때 두 키를 지운다 |

- 토큰 값은 로그나 토스트에 찍지 않는다.

### 3.2 요청에 붙이기

- 모든 요청은 `ApiClient`를 거친다. `ApiClient`는 A1을 뺀 모든 요청에 `Authorization: Token <Session.getToken()>`을 붙인다. 이미지(`/media/...`) 내려받기에도 붙인다(계약의 "A1을 제외한 모든 요청").
- 소스의 고정 토큰 문자열 4곳(`MainActivity`, `PostActivity`, `DetailActivity`, `EditActivity`)은 모두 사라진다. 뒤의 둘은 파일째 지운다.

### 3.3 로그아웃

미션 보드의 "로그아웃" 버튼(1.2⓪)을 누르면 확인 대화상자 없이 바로 아래를 차례로 한다.

1. `stopService`로 `AlertService`를 멈춘다(4.1). 상시 표시 알림도 함께 사라진다.
2. 이 앱이 띄운 알림을 모두 지운다(`NotificationManager.cancelAll()`). 다음 계정이 아이일 수 있으므로 교육자용 푸시 알림을 남기지 않는다.
3. `AlertState.clear()`로 메모리의 알림 기록(`hadAlert`, `latest`)을 지운다.
4. `Session.clear()`로 토큰과 `role`을 지운다.
5. `LoginActivity`를 `FLAG_ACTIVITY_NEW_TASK | FLAG_ACTIVITY_CLEAR_TASK`로 시작한다. 작업 스택이 비워지므로 뒤로 가기로 보드에 돌아오지 않는다.

- 계약에 토큰 폐기 API가 없으므로 서버 쪽 토큰은 그대로 두고 기기에서만 지운다(C-1의 "저장한 토큰을 지우고").
- 한 기기를 교육자와 아이가 함께 쓸 때 이 버튼으로 계정을 바꾼다(요구조건 4.2).

---

## 4. 알림 조회와 표시 — C-2, C-3

교육자가 앱 화면을 닫아도 푸시 알림을 받도록, 30초 조회를 화면이 아닌 **포그라운드 서비스 `AlertService`**가 맡는다. 보드 화면은 서비스가 받은 결과를 받아 알림 카드만 그린다. FCM은 쓰지 않는다(요구조건 3.7).

### 4.1 백그라운드 조회 — `AlertService`

- **방식**: `Service`를 포그라운드 서비스로 띄운다. `WorkManager`는 주기가 최소 15분이라 30초 조회에 맞지 않아 쓰지 않는다.
  - 서비스 유형은 `specialUse`로 선언한다. 30초마다 서버를 확인하는 용도는 다른 유형(`dataSync`는 Android 15부터 하루 6시간 제한)에 맞지 않기 때문이다.
  - 서비스 안에서 메인 스레드 `Handler`로 30초(`ApiConfig.ALERT_INTERVAL_MS = 30_000`)마다 `Runnable`을 돌리고, 요청 자체는 `Background`(5.1)로 보낸다. 토큰은 `Session`에서 읽는다.
  - `onStartCommand`는 `START_NOT_STICKY`를 돌려준다. 시스템이 서비스를 죽인 뒤 되살리는 복구는 설계하지 않는다(고정된 결정 8).
- **언제 시작**: `MainActivity`가 A9 응답에서 `role == educator`를 확인할 때마다 `startForegroundService`로 부른다. 이미 돌고 있으면 그대로 두고 즉시 1회 조회만 한다(4.4의 "지금 조회"). 앱 화면이 앞에 있을 때 시작하므로 Android의 백그라운드 시작 제한에 걸리지 않는다.
- **언제 멈춤**: 로그아웃(3.3)에서 `stopService`. A9가 `role == child`이면(아이 계정) 시작하지 않고, 혹시 돌고 있으면 `stopService`로 멈춘다. 그래서 아이 계정에서는 서비스가 돌지 않는다.
- **화면을 닫아도**: 뒤로 가기로 보드를 닫거나 최근 앱 목록에서 앱을 지워도 서비스는 남아 계속 조회한다. 기기 설정에서 강제 종료하면 멈춘다(요구조건 3.7).
- **재부팅**: 다시 시작하지 않는다. 재부팅 뒤에는 교육자가 앱을 한 번 열면(저장된 토큰으로 바로 보드) 서비스가 다시 시작된다. 부팅 수신기와 권한을 늘리지 않으려는 것이다.
- **상시 표시 알림**: 포그라운드 서비스는 알림을 하나 띄워 두어야 한다.

| 항목 | 값 |
| :--- | :--- |
| 채널 ID / 이름 | `alert_service` / "알림 확인 중" |
| 중요도 | `IMPORTANCE_LOW` (소리 없이 알림 창에만) |
| 알림 ID | 고정값 `SERVICE_NOTIFICATION_ID = 2` |
| 제목 / 본문 | "정리 알림을 받는 중이에요" / "물건이 3개 이상 쌓이면 알려 드려요" |
| 누르면 | 미션 보드를 연다(4.3과 같은 `PendingIntent`) |

### 4.2 "새 알림"의 기준

- 서버는 `detected` Post 한 건을 계속 덮어쓰므로 알림의 `post_id`는 구성이 바뀌어도 같을 수 있다. 그래서 **`post_id`로 판단하지 않고, 알림이 "없음 → 있음"으로 바뀐 순간을 새 알림으로 본다**(계약의 알림 규칙).
- 판단은 서비스가 한다. 같은 프로세스 안의 공유 객체 `AlertState`가 `boolean hadAlert`(처음엔 `false`)와 마지막 응답(`AlertItem latest`, 없으면 `null`)을 가진다. 매 조회에서
  - 응답에 알림이 있고 `hadAlert == false`이면 새 알림이다. Android 알림(4.3)을 띄운다.
  - 조회가 끝나면 `hadAlert`와 `latest`를 이번 응답으로 바꾸고, 보드 화면에 알린다(4.4).
- 알림이 이어지는 동안 물건이 더 쌓여 구성이 바뀌어도 Android 알림을 다시 띄우지 않는다. 카드 내용(사진, 정리 대상, 감지 시각)만 새 응답으로 바뀐다.
- 미션을 만들거나 물건이 3개 미만으로 줄어 알림이 `[]`이 되었다가, 다시 3개 이상이 되거나 미션을 취소해 알림이 생기면 새 알림으로 다시 알린다.
- 값은 저장하지 않는다. 서비스가 새로 시작되면 현재 걸려 있는 알림을 한 번 다시 알린다.

### 4.3 Android 알림 (푸시 알림)

| 항목 | 값 |
| :--- | :--- |
| 채널 ID / 이름 | `clutter_alert` / "정리 알림" |
| 중요도 | `IMPORTANCE_DEFAULT` (소리 + 상태 표시줄) |
| 채널 생성 | `AlertNotifier.createChannels(context)`가 이 채널과 4.1의 `alert_service` 채널을 함께 만든다. `MainActivity.onCreate`와 `AlertService.onCreate`에서 호출(여러 번 불러도 무해) |
| 알림 ID | 고정값 `ALERT_NOTIFICATION_ID = 1` — 알림은 많아야 1건이므로 새 알림은 이전에 남아 있던 것을 덮어쓴다 |
| 아이콘 | `R.mipmap.ic_launcher` (새 아이콘 리소스를 만들지 않는다) |
| 제목 | `"물건 %d개가 쌓였어요"` (`total`) |
| 본문 | `"책 2개, 컵 1개 · 눌러서 미션을 만들어 보세요"` |
| 누르면 | `MainActivity`를 여는 `PendingIntent` (`FLAG_IMMUTABLE`, 인텐트 플래그 `NEW_TASK \| CLEAR_TOP \| SINGLE_TOP`). 앱이 닫혀 있으면 새로 열고, 떠 있으면 보드를 앞으로 가져온다. `setAutoCancel(true)` |
| 지우기 | "미션 생성"이 성공하면 `cancel(ALERT_NOTIFICATION_ID)`, 로그아웃하면 `cancelAll()` |

- **권한**: `minSdk 33`이므로 `POST_NOTIFICATIONS`를 선언하고, 처음 교육자로 확인될 때 서비스를 시작하기 전에 `ActivityResultContracts.RequestPermission`으로 요청한다. 권한이 없으면 푸시 알림과 상시 알림이 보이지 않을 뿐 서비스와 알림 카드는 그대로 동작한다(분기 설계는 하지 않는다).
- 푸시 알림으로 앱이 열리면 `LoginActivity`를 거치지 않고 바로 보드가 열린다. 교육자는 이미 로그인해 있기 때문이다(토큰 저장, 3.1).

### 4.4 서비스와 보드 화면의 결과 나누기

- 조회는 서비스 한 곳에서만 한다. 보드 화면은 A6을 직접 부르지 않는다.
- **`AlertState`**(공유 객체, `static` 필드 모음): `hadAlert`, `latest`, 그리고 리스너 하나(`Listener onChanged(AlertItem latest)`). 서비스가 조회를 마치면 메인 스레드에서 값을 바꾸고 리스너를 부른다.
- **보드 화면**
  - `onResume`: 리스너로 자신을 등록하고, `AlertState.latest`로 카드를 바로 그린다. 푸시 알림을 눌러 앱이 새로 열렸을 때 조회를 기다리지 않고 카드가 보이는 이유다(시나리오 A-2). 이어서 서비스에 "지금 조회"를 요청한다(`startForegroundService`에 `ACTION_POLL_NOW`). 미션 취소 뒤 돌아왔을 때 30초를 기다리지 않고 카드가 다시 보인다(시나리오 D-3).
  - `onPause`: 리스너를 해제한다.
  - 리스너가 불리면 카드를 다시 그린다. `latest == null`이면 카드를 숨기고, 아니면 사진·정리 대상·감지 시각을 채워 보인다. 알릴지 말지(3개 미만, 미션 진행 중)는 서버의 A6 규칙이 정하고 앱은 응답을 그대로 그린다.
- **사진**: 서비스는 응답의 `detected_date`가 `AlertState.latest`의 것과 다를 때(또는 `latest`가 없을 때)만 `image`를 내려받아 `latest.image`에 담는다. 같으면 이전 사진을 그대로 쓴다. 같은 `post_id`라도 덮어쓰면 계약상 `published_date`가 바뀌어 `detected_date`도 바뀌므로, 사진이 바뀐 경우를 놓치지 않으면서 알림이 걸려 있는 동안 30초마다 같은 사진을 받지 않는다.
- **미션 생성 직후**(1.3): 보드가 `AlertState.clear()`(`hadAlert = false`, `latest = null`)를 부른다. 이후 미션을 취소해 알림이 다시 생기면 새 알림으로 알리게 된다.

---

## 5. 공통 구성

### 5.1 네트워크 계층

`HttpURLConnection` + `org.json`은 유지한다(새 라이브러리를 넣지 않는다). 대신 Activity마다 흩어진 `AsyncTask` 안쪽 클래스를 두 클래스로 모은다.

- **`ApiClient`** — 모든 메서드는 동기로 동작하고 백그라운드 스레드에서만 부른다.

| 메서드 | 쓰는 API | 내용 |
| :--- | :--- | :--- |
| `String login(String username, String password)` | A1 | `application/x-www-form-urlencoded` POST, 토큰 문자열 반환 |
| `JSONArray getPosts(String status)` | A3 | `?status=` 붙여 GET |
| `JSONObject getPost(int id)` | A4 | GET |
| `JSONArray getAlerts()` | A6 | GET (`[]` 또는 1건) |
| `JSONObject createMission()` | A7 | 본문 없는 POST |
| `JSONObject complete(int id, byte[] jpeg)` | A8 | multipart POST, 필드 `image` |
| `JSONObject getSummary()` | A9 | GET |
| `JSONObject cancelMission(int id)` | A10 | 본문 없는 POST |
| `Bitmap getBitmap(String url, int sampleSize)` | 이미지 | `127.0.0.1`·`localhost`를 `10.0.2.2`로 바꾸는 지금 규칙 유지. `sampleSize`는 `inSampleSize`로 쓴다(목록 2, 상세·알림 1) |

  - 공통 처리: 토큰 헤더, 타임아웃 한 가지 값(`ApiConfig.TIMEOUT_MS = 10_000`, 연결·읽기 모두. A8의 서버 객체 인식 시간을 넉넉히 덮는 값), 응답 본문을 UTF-8로 끝까지 읽기(지금 `CameraActivity`는 `readLine()` 한 줄만 읽는다).
  - 기대한 코드(200/201)가 아니면 `IOException("HTTP <코드>")`을 던지고, 호출한 화면이 토스트로 보여준다.
- **`Background`** — `Executors.newFixedThreadPool(4)` 하나와 메인 스레드 `Handler`. `Background.run(Callable<T> work, Consumer<T> onDone)` 한 가지 형태만 둔다. 예외가 나면 `onDone` 대신 토스트를 띄울 수 있도록 `Consumer<Exception> onError`를 받는 오버로드를 하나 더 둔다.
- **`ApiConfig`** — 경로 상수를 모은다. `SITE_URL` 전환 방식(주석으로 로컬/배포 전환)은 그대로 둔다.

```java
LOGIN_URL   = SITE_URL + "/api-token-auth/";
POST_URL    = SITE_URL + "/api_root/Post/";
ALERT_URL   = SITE_URL + "/api_root/alert/";
MISSION_URL = SITE_URL + "/api_root/mission/";
SUMMARY_URL = SITE_URL + "/api_root/summary/";
static String postUrl(int id)     { return POST_URL + id + "/"; }
static String completeUrl(int id) { return POST_URL + id + "/complete/"; }
static String cancelUrl(int id)   { return POST_URL + id + "/cancel/"; }
ALERT_INTERVAL_MS = 30_000; TIMEOUT_MS = 10_000; PHOTO_MAX_SIDE = 640; PHOTO_JPEG_QUALITY = 85;
// FRAME_URL 삭제
```

### 5.2 종류명 표시 — `Labels`

- 화면에 보이는 정리 대상·카메라 결과 표시·알림 문구는 **한글 종류명**으로 바꾼다. 아이가 읽을 문구이고, 요구조건의 예시도 "책 1/2, 컵 1/1"이기 때문이다.
- 제목(`title`, 예 `book 2, cup 1`)은 서버 값 그대로 둔다. 시나리오 A-4가 `book 2, cup 1` 카드를 그대로 쓰고, 제목 검색(C-5)도 서버 제목 기준이기 때문이다.
- `Labels.KO`: COCO 영문명 → 한글. 계약의 "정리 대상이 되는 종류" 기본 12종(엣지 허용 목록의 기본값)만 담고, 그 밖의 종류는 영문명을 그대로 보여준다.

| 영문 | 한글 | 영문 | 한글 | 영문 | 한글 |
| :--- | :--- | :--- | :--- | :--- | :--- |
| backpack | 가방 | book | 책 | bottle | 병 |
| bowl | 그릇 | cell phone | 휴대폰 | cup | 컵 |
| remote | 리모컨 | scissors | 가위 | sports ball | 공 |
| spoon | 숟가락 | teddy bear | 곰 인형 | toothbrush | 칫솔 |

- 도우미 메서드
  - `Labels.name(String cls)` → 한글 또는 원문
  - `Labels.targets(JSONObject targets)` → `"책 2개, 컵 1개"` (키 알파벳순. `{}`이면 "없음")
  - `Labels.progress(JSONObject detected, JSONObject targets)` → `"책 2/2, 컵 0/1"` (`targets`의 키 알파벳순)
  - `Labels.status(String status)` → "감지 기록" / "정리 필요" / "정리 완료"

### 5.3 시각 표시

- 시각 문자열은 `OffsetDateTime.parse()` 후 `Asia/Seoul`로 바꿔 보여준다. 서버가 어떤 오프셋으로 보내도 한국 시각으로 보인다.
- 목록·상세 날짜는 `"MM-dd HH:mm"`, 알림 감지 시각은 `"MM-dd HH:mm 감지"`, 상세 완료 시각은 `"완료 MM-dd HH:mm"`.
- 목록 날짜는 `published_date`를 쓴다. 지금의 `created_date` 대체 처리는 계약상 둘 다 서버가 채우므로 없앤다.

### 5.4 데이터 모델

- **`PostItem`**(수정): `id`, `title`, `publishedDate`, `imageUrl`, `status`, `targets`(`JSONObject`), `rewardPoints`, `completedDate`(null 가능), `image`(`Bitmap`). `static PostItem fromJson(JSONObject)`를 둔다. 앱이 쓰지 않는 `text`는 모델에서 뺀다.
- **`AlertItem`**(신규): `targets`(`JSONObject`), `total`, `imageUrl`, `detectedDate`, `image`(`Bitmap`). `static AlertItem fromJson(JSONObject)`. A6 응답 배열의 첫 항목만 쓴다(많아야 1건).
- 목록은 지금처럼 Post를 받은 뒤 같은 백그라운드 작업 안에서 썸네일을 차례로 내려받아 한 번에 보여준다. 이때 캐시(1.2)에 있는 URL은 건너뛰고, 새로 받는 것만 줄여 디코딩한다.

---

## 6. 화면별로 부르는 API

| 화면 | 시점 | API | 요청 | 응답에서 쓰는 것 |
| :--- | :--- | :--- | :--- | :--- |
| 로그인 | 로그인 버튼 | A1 `POST /api-token-auth/` | 폼 `username`, `password` (토큰 없음) | `token` → `Session` |
| 미션 보드 | `onResume`, 탭 전환, 새로고침, 미션 생성 후 | A9 `GET /api_root/summary/` | — | `todo_count`, `today_stamps`, `total_stamps` → 배너, `role` → 분기 |
| 미션 보드 | 위와 같음 | A3 `GET /api_root/Post/?status=todo` 또는 `done` | — | 카드 목록(`id`, `title`, `published_date`, `image`, `status`) |
| 미션 보드 | 각 카드 그릴 때 | 이미지 GET | — | 썸네일 (알림 사진은 서비스가 받는다, 4.4) |
| 미션 보드 | 로그아웃 | 없음 | — | 기기에서만 토큰을 지운다(3.3) |
| `AlertService`(교육자, 화면 없이도) | 30초마다, 보드 `onResume`의 "지금 조회" 요청 | A6 `GET /api_root/alert/` | — | `[]`이면 카드 숨김. 1건이면 `targets`, `total`, `image`, `detected_date` (`post_id`는 쓰지 않는다) |
| 알림 카드 | "미션 생성" | A7 `POST /api_root/mission/` | 내용 없음 | 201이면 성공으로 본다 |
| 미션 상세 | `onCreate`, 카메라에서 돌아올 때 | A4 `GET /api_root/Post/<id>/` | — | `title`, `published_date`, `image`, `status`, `targets`, `completed_date`, `reward_points` |
| 미션 상세 | "미션 취소" 확인(교육자, todo) | A10 `POST /api_root/Post/<id>/cancel/` | 내용 없음 | 200이면 성공으로 보고 보드로 돌아간다 |
| 인증 카메라 | "찍기"를 누를 때마다 한 번 | A8 `POST /api_root/Post/<id>/complete/` | multipart `image` (사진 한 장) | `matched`, `detected`, `targets` |

- A2는 엣지가 부르므로 앱은 쓰지 않는다. A5는 계약에서 없어졌다.
- 기존 `POST /frame/`, `POST /api_root/Post/`(수동 게시), `PATCH`·`DELETE /api_root/Post/<id>/`는 더 부르지 않는다. 삭제 자리는 A10이 대신한다.

---

## 7. 변경할 파일 목록

경로는 `app/src/main/` 기준이다.

### 7.1 새로 만드는 파일

| 파일 | 내용 |
| :--- | :--- |
| `java/.../LoginActivity.java` | 로그인 화면, 저장된 토큰이 있으면 바로 보드로 |
| `java/.../Session.java` | 토큰·`role` 저장과 삭제 (`SharedPreferences`) |
| `java/.../ApiClient.java` | 요청 공통 처리, A1·A3·A4·A6~A10, 이미지 |
| `java/.../Background.java` | 스레드 풀 실행 + 메인 스레드 콜백 |
| `java/.../Labels.java` | 종류명 한글화, 정리 대상·진행·상태 문구 |
| `java/.../AlertItem.java` | 알림 한 건 모델 |
| `java/.../AlertNotifier.java` | 채널 두 개 생성, 푸시 알림 표시(고정 ID)·삭제·전체 삭제, 상시 알림 만들기 |
| `java/.../AlertService.java` | 포그라운드 서비스. 30초 A6 조회, 새 알림 판단, 푸시 알림, `ACTION_POLL_NOW` 처리 (4.1~4.2) |
| `java/.../AlertState.java` | 서비스와 보드가 나누는 공유 객체: `hadAlert`, `latest`, 리스너, `clear()` (4.4) |
| `res/layout/activity_login.xml` | 아이디·비밀번호·로그인 버튼 |
| `res/drawable/bg_badge_todo.xml`, `bg_badge_done.xml`, `bg_badge_detected.xml` | 상태 배지 배경(옅은 색, 모서리 6dp) |
| `res/values/dimens.xml` | 화면 구성도의 간격·모서리·높이·글자 크기 (1.0) |
| `res/color/shutter_ring.xml` | 셔터 고리·글자 색(켜짐 흰색, 꺼짐 회색) |
| `res/drawable/bg_banner.xml`, `bg_card.xml`, `bg_input.xml`, `bg_targets.xml`, `bg_logo.xml`, `bg_dialog.xml`, `bg_photo.xml`, `bg_photo_large.xml`, `bg_stamp_ring.xml` | 요약 배너, 미션 카드, 입력창, 정리 대상 상자, 로그인 로고, 대화상자, 사진 자리(점선), 스탬프 고리 |
| `res/drawable/ic_camera.xml`, `ic_check.xml` | "정리 완료 인증" 버튼의 카메라 아이콘, 스탬프 대화상자의 체크 아이콘(선 아이콘) |
| `res/layout/dialog_cancel.xml`, `dialog_stamp.xml` | 미션 취소 확인 창, 스탬프 획득 대화상자 |

### 7.2 고치는 파일

| 파일 | 바뀌는 점 |
| :--- | :--- |
| `AndroidManifest.xml` | LAUNCHER를 `LoginActivity`로 옮김, 권한 `POST_NOTIFICATIONS`·`FOREGROUND_SERVICE`·`FOREGROUND_SERVICE_SPECIAL_USE` 추가, `<service android:name=".AlertService" android:exported="false" android:foregroundServiceType="specialUse">`와 그 안의 `<property android:name="android.app.PROPERTY_SPECIAL_USE_FGS_SUBTYPE" android:value="30초마다 정리 알림 확인"/>` 추가, 저장공간 권한 3개(`WRITE`/`READ`/`MANAGE_EXTERNAL_STORAGE`) 삭제, `PostActivity`·`EditActivity` 항목 삭제, `MainActivity`에 `android:launchMode="singleTop"`, `CameraActivity`에 어두운 테마 `Theme.PhotoViewer.Camera`, `android:allowBackup="false"`로 바꾸고 `dataExtractionRules`·`fullBackupContent` 속성 삭제(토큰이 백업으로 기기 밖에 복사되지 않게) |
| `res/xml/network_security_config.xml` | `base-config`의 평문 허용을 빼고, `domain-config`로 `10.0.2.2`(에뮬레이터 로컬 서버)만 평문 허용. 배포 서버는 https |
| `app/build.gradle.kts` | `implementation(libs.constraintlayout)`와 테스트 의존성 3줄(`junit`, `ext-junit`, `espresso-core`) 삭제 — 초기 정리에서 반영함(`testInstrumentationRunner`도 삭제) |
| `gradle/libs.versions.toml` | `constraintlayout`, `junit`, `junitVersion`, `espressoCore` 버전과 라이브러리 항목 삭제 — 초기 정리에서 반영함 |
| `ApiConfig.java` | 경로 상수 추가, `FRAME_URL` 삭제 (5.1) |
| `PostItem.java` | 필드 추가·`text` 삭제, `fromJson` (5.4) |
| `ImageAdapter.java` | 상태 배지 바인딩, 리스트를 바꾸는 메서드(어댑터를 한 번만 만들기 위해) |
| `MainActivity.java` | 요약 배너, 탭, 알림 카드(`AlertState` 리스너, `onResume`의 지금 조회 요청), 분기(서비스 시작·멈춤, 알림 권한 요청), 로그아웃(서비스 멈춤 포함), `AsyncTask` 제거, 고정 토큰 제거, 업로드 진입 제거, 어댑터 한 번 생성, 썸네일 축소 디코딩·URL 캐시, 쓰지 않는 상수·"Download" 토스트·상태 줄 제거 |
| `DetailActivity.java` | A4로 다시 그리기, 정리 대상·상태·완료 시각, 인증 버튼(아이), 삭제를 "미션 취소"(교육자, 확인 창 → A10)로 전환, 본문·수정·카메라 게이트 제거 |
| `CameraActivity.java` | 후면 카메라, 셔터 버튼으로 한 장 A8 전송(토큰), 결과 표시, 스탬프 대화상자. `Handler` 반복 전송 제거 |
| `res/layout/activity_main.xml` | 상단 버튼 줄(새로고침·로그아웃), 배너, 알림 카드 한 장(`alertCard`: 사진·제목·정리 대상·감지 시각·"미션 생성"), `TabLayout`. 상태 줄 `textView` 삭제 |
| `res/layout/item_image.xml` | 상태 배지·날짜 줄 추가, 흰 카드(테두리·모서리 12dp)와 썸네일 150dp |
| `res/layout/activity_detail.xml` | 상태 배지·날짜 줄, 정리 대상, 완료 시각, 인증 버튼. 삭제 버튼(`btnDelete`)은 `btnCancel` "미션 취소"로 바꾸고, 본문·수정 버튼은 삭제 |
| `res/layout/activity_camera.xml` | 결과 표시 글씨 키움, 안내 문구 줄(`hintText`) 추가, 아래 가운데 셔터 버튼(`btnShutter`, 흰 고리) 추가, 어두운 바탕 |
| `res/values/colors.xml` | 화면 구성도의 색: 바탕·글자·테두리, 역할 색(교육자 파랑·아이 분홍), 배지 글자색·바탕색, 카메라 색 (1.0) |
| `res/values/strings.xml` | `app_name`을 "정리정돈 스탬프"로, 레이아웃과 코드의 화면 문구를 모두 이곳으로 |
| `res/values/themes.xml` | 밝은 테마로 고정, 카메라 테마, 버튼 스타일 `Stamp.Button.*`, 입력창·탭·배지·사진 모서리 스타일 (1.0) |
| `Labels.java` | `bindBadge`가 배지 글자색도 넣는다 |
| `res/layout/activity_login.xml` | 로고·안내 문구·입력 라벨 추가, 화면 구성도의 크기와 버튼 모양 |

### 7.3 지우는 파일

| 파일 | 이유 |
| :--- | :--- |
| `java/.../PostActivity.java`, `res/layout/activity_post.xml` | 수동 게시는 요구조건에 없다. 게시는 엣지만 한다 |
| `java/.../EditActivity.java`, `res/layout/activity_edit.xml` | 아이는 사진으로 인증하기만 한다(고정된 결정 7). A5도 없어졌다 |
| `res/xml/backup_rules.xml`, `res/xml/data_extraction_rules.xml` | 내용이 빈 템플릿이고, 자동 백업을 끄므로 쓰지 않는다 |
| `res/values-night/themes.xml` | 기본 `themes.xml`과 같은 내용이다. `Theme.Material3.DayNight`가 다크 모드를 처리한다. 초기 정리에서 삭제함 |
| `app/src/test/.../ExampleUnitTest.java`, `app/src/androidTest/.../ExampleInstrumentedTest.java` | 템플릿 테스트다. 이 프로젝트는 테스트를 설계하지 않는다(빈 `test`·`androidTest` 폴더도 함께 지운다). 초기 정리에서 삭제함 |

- 의존성은 `constraintlayout`과 테스트 3종만 뺀다(7.2). 새로 넣는 것은 없다. `TabLayout`·`MaterialCardView`는 이미 있는 `material`, `ListenableFuture`는 CameraX가 가져오는 의존성으로 충분하다. `activity`는 `appcompat`이 끌어오지만 `registerForActivityResult`를 직접 쓰므로 명시해 둔다.
- 구현을 시작하기 전에 `.\gradlew.bat clean`으로 예전 빌드 산출물(`app/build/` 약 43MB, `build/`)을 지운다. 소스가 아니고 `.gitignore` 대상이다. 초기 정리에서 삭제함.
- 남은 삭제 대상(`PostActivity`·`EditActivity`와 레이아웃, `backup_rules.xml`·`data_extraction_rules.xml`)은 1차 구현 1단계에서 7.2의 수정과 함께 지웠다(10.1).

---

## 8. 요구조건·시나리오 대응

### 8.1 C-1 ~ C-8

| ID | 다루는 곳 |
| :--- | :--- |
| C-1 | 1.1 로그인, 3.1~3.2 `Session`·`ApiClient`, 3.3 로그아웃(1.2⓪ 버튼), 7.2 고정 토큰 제거 |
| C-2 | 4.1 포그라운드 서비스 `AlertService`의 30초 조회(교육자로 확인될 때 시작, 로그아웃에 멈춤, 앱을 닫아도 계속), 4.2 새 알림 기준, 4.3 푸시 알림과 누르면 보드 열기, 4.4·1.2② 앱이 켜져 있을 때 같은 결과로 알림 카드 갱신 |
| C-3 | 1.3 알림 카드(사진·정리 대상·감지 시각·"미션 생성" → A7) |
| C-4 | 1.2③⑤ `할 일`/`완료` 탭(A3 `status`), 카드의 상태 배지 |
| C-5 | 1.2④ 제목 검색(메모리 필터, 기존 유지) |
| C-6 | 1.2① 요약 배너(A9 `todo_count`, `today_stamps`, `total_stamps`) |
| C-7 | 1.4 정리 대상·상태 표시, `todo`일 때 아이 "정리 완료 인증" / 교육자 "미션 취소"(확인 창 → A10), 수정·삭제 버튼 제거, 2.2 분기표 |
| C-8 | 1.5 후면 카메라, "찍기" 셔터로 한 장 A8(자동 반복 없음), 부족하면 "책 1/2, 컵 1/1" 표시 후 다시 찍기, 일치하면 스탬프 대화상자 후 닫기 |

### 8.2 시나리오 A — 교육자가 알림을 받고 미션을 만든다

| 단계 | 설계에서 처리하는 곳 |
| :--- | :--- |
| 상황: 한 번 로그인해 두고 앱을 닫음 | 1.1 A1 → `Session` 저장 → 보드의 A9 `role == educator` → 4.1 알림 권한 요청 후 `AlertService` 시작. 앱을 닫아도 서비스는 남는다 |
| A-1 앱을 닫아 둔 채 "물건 3개가 쌓였어요" 푸시 알림 | 4.1 서비스의 30초 A6 조회 → 4.2 알림 "없음 → 있음" → 4.3 푸시 알림 |
| A-2 푸시 알림 클릭 → 앱이 열리고 보드 상단에 카드 | 4.3 `PendingIntent` → 저장된 토큰으로 바로 `MainActivity` → 4.4 `onResume`에서 `AlertState.latest`로 카드 표시 + 지금 조회 |
| A-3 사진·정리 대상·감지 시각 확인 | 1.3 카드 구성("책 2개, 컵 1개", "11-16 10:20 감지") |
| A-4 "미션 생성" → 카드 닫힘, `할 일`에 카드, 남은 미션 +1 | 1.3 A7(내용 없음) → 카드 숨김·푸시 알림 삭제·`AlertState.clear()` → `할 일` 탭 선택 → A3·A9 재조회 |

### 8.3 시나리오 B — 아이가 미션을 수행하고 인증한다

같은 기기에서 시나리오 A에 이어 진행하면, 교육자가 먼저 로그아웃(3.3)한 뒤 B-1을 시작한다.

| 단계 | 설계에서 처리하는 곳 |
| :--- | :--- |
| B-1 로그인 → "남은 미션 1건 · 오늘 스탬프 0개 · 누적 0개" | 1.1 → 1.2① A9 배너 |
| B-2 `할 일`에서 `book 2, cup 1` 카드 클릭 → 상세 | 1.2③⑤ 탭·제목 → `DetailActivity(id)` |
| B-3 정리 대상 확인 → "정리 완료 인증" → 후면 카메라 | 1.4 A4, "책 2개, 컵 1개", 버튼(todo·아이) → 1.5 `DEFAULT_BACK_CAMERA` |
| B-4 책 2권만 담고 셔터 → "책 2/2, 컵 0/1", 다시 찍을 수 있음 | 1.5 "찍기" → 한 장 A8 → `matched=false` → `Labels.progress`, 셔터 다시 켬, 카메라 열린 채 |
| B-5 전부 담고 셔터 → 스탬프 알림 → 상세, `정리 완료` | 1.5 "찍기" → 한 장 A8 → `matched=true` → 대화상자 → `RESULT_OK` → 1.4 A4 재조회 |
| B-6 보드 → `완료` 탭, "남은 미션 0건 · 오늘 스탬프 1개 · 누적 1개" | 1.2 `onResume` A9·A3 재조회. 미션은 `할 일` 목록에서 빠지고 `완료` 탭에서 보인다 |

### 8.4 시나리오 C — 교육자가 결과를 확인한다

| 단계 | 설계에서 처리하는 곳 |
| :--- | :--- |
| C-1 `완료` 탭 → `정리 완료` 배지 | 1.2③ A3 `status=done`, 상태 배지 |
| C-2 카드 클릭 → 정리 대상·완료 상태 | 1.4 A4, 정리 대상·"정리 완료" 배지·완료 시각. 교육자에게는 버튼이 없다 |
| C-3 웹 블로그 | 서버 파트(S-10). 앱은 관여하지 않는다 |

### 8.5 시나리오 D — 교육자가 미션을 취소한다

| 단계 | 설계에서 처리하는 곳 |
| :--- | :--- |
| D-1 `할 일`에서 카드 클릭 → "미션 취소" 버튼 | 1.4 A4, `todo`·교육자 → `btnCancel` 표시 (2.2) |
| D-2 "미션 취소" → 확인 → 보드, `할 일`에서 사라짐, 남은 미션 -1, 스탬프 그대로 | 1.4 확인 창 → A10 → `finish()` → 1.2 `onResume` A9·A3 재조회 |
| D-3 물건이 3개 이상 그대로면 알림 카드 다시 표시 | 4.4 보드 `onResume`의 "지금 조회" 요청 → 서비스가 바로 A6, 이후 4.1 30초 주기. 미션 중에는 알림이 `[]`이었으므로 4.2 기준으로 새 알림이 되어 푸시 알림도 다시 뜬다. 다시 알릴지는 서버의 A6 규칙이 정한다. A10 응답(남은 `detected` Post)은 쓰지 않고 200이면 성공으로 본다 |

### 8.6 완료 판정(요구조건 6장)과의 관계

| 항목 | 앱에서 보이는 곳 |
| :--- | :--- |
| 1 책 2개만 → 알림 없음 | A6이 `[]`이므로 카드·Android 알림이 생기지 않는다 |
| 2 책 2개 + 컵 1개, 또는 책 3개 → 앱을 닫아 둔 교육자 기기에 푸시 알림, 누르면 알림 카드 | 4.1 서비스 조회 → 4.2 → 4.3 푸시 알림 → 4.4 카드 |
| 3 "미션 생성" → 아이의 `할 일` | 1.3, 1.2 |
| 4 책 2개만 찍음 → "책 2/2, 컵 0/1", 셔터를 누르지 않으면 전송 없음 | 1.5 (반복 전송 제거, 셔터를 누를 때만 A8) |
| 5 전부 찍음 → `done`, 오늘·누적 스탬프 +1 | 1.5 → 1.4 → 1.2① |
| 6 미션 진행 중 물건이 3개로 줄어도 알림 없음 | 서버의 A6 규칙. 앱은 `[]`을 받아 카드를 숨긴 채로 둔다(4.4) |
| 7 미션 취소 → `할 일`에서 사라짐, 스탬프 그대로, 아이에게는 버튼 없음 | 1.4 "미션 취소"(교육자만) → A10 → 1.2 재조회, 2.2 분기표 |
| 8 수정·삭제 화면 없음 | 1.4(수정·삭제 버튼 제거), 7.3(`EditActivity`, `PostActivity` 삭제), 6장(`PATCH`·`DELETE` 미사용) |
| 9, 10 감시 영역·사람·엣지 사진 | 엣지 파트. 앱은 관여하지 않는다 |
| 11 가정 A의 알림·기록이 가정 B에 보이지 않음 | 서버가 토큰의 가정으로 범위를 정한다. 앱은 받은 대로 그리므로, 가정 B 교육자 기기의 `AlertService`는 `[]`을 받아 푸시를 띄우지 않고, 보드·상세에도 가정 A의 기록이 없다. 앱이 따로 하는 일은 없다(0장 머리말, 2.2) |
| 12 아이는 생성·취소 불가, 교육자는 인증 불가 | 2.2 분기표: "미션 생성"(알림 카드)·"미션 취소"는 `role == educator`에만, "정리 완료 인증"은 `role == child`에만 보인다. 서버도 403으로 막는다 |

### 8.7 현장 테스트(요구조건 7장) 중 앱에 닿는 항목

| 항목 | 앱에서 확인하는 곳 |
| :--- | :--- |
| T12 가정 B 계정으로 로그인 → 알림·감지 기록·미션 없음, 푸시 없음 | 로그아웃(3.3) 후 가정 B 계정으로 로그인. 보드의 두 탭이 비어 있고, 교육자라면 `AlertService`가 돌아도 A6이 `[]`이라 알림 카드·푸시가 없다(4.2) |
| T13 아이 화면에 생성·취소 없음, 교육자 화면에 인증 없음 | 2.2 분기표, 1.3(알림 카드는 교육자만), 1.4(상세 버튼) |

---

## 9. 계약 변경 제안

열린 제안은 없다. 이전에 올린 두 제안은 기획 세션이 요구조건과 계약에 반영했다.

| 제안 | 처리 |
| :--- | :--- |
| `text`가 완료 전에는 엣지의 문자열이라 아이 메모처럼 보이는 문제 | 메모 기능을 없애는 것으로 해소. C-9와 A5가 빠졌고, `text`는 엣지가 쓴 감지 설명으로 정해졌다. 앱은 `text`를 보여주지도 고치지도 않는다(1.4) |
| 로그아웃 버튼 | 채택. C-1에 들어갔고 3.3에 설계했다 |

### 요구조건 밖 제안 — 화면 구성도에는 있으나 구현하지 않은 것

화면 구성도를 앱에 반영하면서(10.3), 요구조건 4.1의 화면 구성 요소에 없는 아래 두 가지는 만들지 않았다. 필요하면 요구조건에 넣어 달라는 제안이다. 계약은 바뀌지 않는다.

| 제안 | 화면 구성도의 위치 | 지금 앱 |
| :--- | :--- | :--- |
| 미션 상세 맨 위의 "미션 보드" 돌아가기 버튼 | 교육자 4·5번, 아이 3번 화면 | 없음. 기기의 뒤로 가기로 보드에 돌아간다 |
| 할 일 목록이 비었을 때의 안내 문구("진행 중인 미션이 없어요. 알림 카드에서 미션을 만들 수 있어요.") | 교육자 3번 화면(미션 생성 전) | 없음. 빈 목록으로 보인다 |

### 서버 세션과 맞춰 볼 점 (계약 변경 아님)

- 미디어 이미지 요청에도 토큰 헤더를 붙인다(3.2). 서버가 미디어를 인증 없이 내주더라도 문제는 없다.

---

## 10. 구현 순서 (구현 지시가 있을 때)

0. `.\gradlew.bat clean`, 7.3의 파일 삭제, 빌드 설정(의존성)·`network_security_config.xml` 정리
1. `ApiConfig`, `Session`, `ApiClient`, `Background`, `Labels`, 모델 두 개
2. `LoginActivity`와 매니페스트(LAUNCHER, 권한, `PostActivity`·`EditActivity` 삭제)
3. `MainActivity`: 상단 버튼 줄(로그아웃 포함), 배너, 탭, 목록, 카드 상태 배지
4. `DetailActivity`(인증 버튼, 미션 취소)
5. `CameraActivity`
6. 알림: `AlertNotifier`, `AlertState`, `AlertService`와 매니페스트 선언, 보드의 알림 카드, 미션 생성
7. 시나리오 A(교육자로 로그인 → 앱을 닫고 푸시 알림 확인) → (로그아웃) → B → C → D 순서로 에뮬레이터에서 확인(`.\gradlew.bat assembleDebug`)

### 10.1 1차 구현 기록 (시나리오 A: 감지 → 알림 → 미션 생성)

2차(A8·A10, 상세의 인증·취소 버튼, 후면 카메라·셔터, `Labels.progress`)는 만들지 않았다. `SITE_URL` 기본값은 에뮬레이터 로컬 `http://10.0.2.2:8000`이고 배포 주소는 주석으로 남겼다.

- **1단계 (기반·로그인·기존 기능 정리)**: 1차 구현에서 반영함. `Session`, `Background`, `ApiClient`(A1·A3·A4·A9·이미지), `LoginActivity`, 매니페스트·`network_security_config.xml` 정리, 7.3의 파일 6개 삭제. `MainActivity`·`DetailActivity`의 고정 토큰과 `AsyncTask`를 걷어냈고, 상세의 수정·삭제와 카메라 게이트, `CameraActivity`의 `/frame/` 반복 전송을 없앴다(카메라는 미리보기만 남고 어느 화면에서도 열지 않는다).
- **2단계 (미션 보드·상세 표시)**: 1차 구현에서 반영함. `Labels`(한글 12종, 정리 대상, 상태 문구·배지, 시각), `PostItem.fromJson`, 보드의 새로고침·로그아웃, 요약 배너(A9, `role` 저장), `할 일`/`완료` 탭, 상태 배지, 검색, 어댑터 한 번 생성, 썸네일 `inSampleSize=2`·URL 캐시. 상세는 A4로 배지·날짜·정리 대상·완료 시각. 앱 이름 "정리정돈 스탬프". `PostItem`은 목록에 쓰는 필드만 두었다(상세는 A4 응답을 바로 쓴다). 배지 모양은 `themes.xml`의 `Badge` 스타일 하나로 묶었다.
- **3단계 (알림·미션 생성)**: 1차 구현에서 반영함. `AlertItem`, `AlertState`, `AlertNotifier`(채널 2개, 푸시·상시 알림), `AlertService`(포그라운드 `specialUse`, 30초 A6, "없음 → 있음"이면 푸시, `ACTION_POLL_NOW`, 감지 시각이 같으면 사진 재사용), 매니페스트 권한 3개·서비스 선언, `ApiClient`에 A6·A7. 보드는 알림 카드와 "미션 생성"(A7 → 카드·푸시 알림 지움, `AlertState.clear()`, `할 일` 탭 갱신), A9 `role`로 서비스 시작·멈춤, 처음 교육자로 확인될 때 알림 권한 요청, 로그아웃 때 서비스 멈춤·`cancelAll()`·`AlertState.clear()`. 보드는 서비스를 언제나 `ACTION_POLL_NOW`로 시작하므로, 서비스는 시작 직후 그 요청으로 한 번 조회하고 이후 30초마다 조회한다.

### 10.2 2차 구현 기록 (시나리오 B·C·D: 인증 → 완료·스탬프, 미션 취소)

- **1단계 (상세 버튼: 정리 완료 인증·미션 취소)**: 2차 구현에서 반영함. `activity_detail.xml`에 `btnVerify`·`btnCancel`(처음엔 숨김). `DetailActivity`는 A4 응답이 `todo`일 때 아이에게 "정리 완료 인증", 교육자에게 "미션 취소"만 보이고 `done`이면 둘 다 숨긴다. "정리 완료 인증"은 `registerForActivityResult`로 `CameraActivity`(`id`, `reward_points`, `targets` JSON 문자열)를 열고 `RESULT_OK`면 A4로 다시 그린다. "미션 취소"는 확인 창 → A10 → 토스트 "미션을 취소했어요" → `finish()`. `ApiClient.cancelMission`(A7과 같은 본문 없는 POST를 `emptyPost` 하나로 묶음), `ApiConfig.cancelUrl`.
- **2단계 (인증 카메라: 후면·셔터·A8)**: 2차 구현에서 반영함. `CameraActivity`는 후면 카메라, 반투명 띠의 큰 `statusText`와 작은 `hintText`, 72dp 원형 `btnShutter` "찍기". 셔터는 카메라가 묶인 뒤에 켜지고 요청 중에는 꺼진다. 누르면 `previewView.getBitmap()` 한 장을 긴 변 640px·JPEG 85로 만들어 A8에 `image`(`photo.jpg`) 하나로 보낸다. 부족하면 `Labels.progress`로 "책 2/2, 컵 0/1"을 보이고 셔터를 다시 켜고, 일치하면 취소 불가 대화상자 "정리 완료! 스탬프 %d개를 받았어요" → "확인" → `RESULT_OK`로 닫는다. `ApiClient.complete`(multipart, 토큰), `ApiConfig.completeUrl`·`PHOTO_MAX_SIDE`·`PHOTO_JPEG_QUALITY`, `Labels.progress`(정리 대상과 키 정렬을 `sortedKeys`로 같이 씀). 요청이 실패하면 토스트만 띄우고 셔터는 꺼진 채로 남는다(예외 처리 생략, 뒤로 가서 다시 열면 된다).

### 10.3 화면 디자인 반영 기록 (화면 구성도 → 앱)

[화면 구성도](https://claude.ai/artifact/L8eDxrN6NLbptsVSVTJpH9)의 교육자 5화면·아이 6화면에 맞춰 화면 모양만 바꿨다. API 호출, 화면 흐름, 알림 서비스 동작은 그대로다.

- **값 모음**: 색·간격·글자 크기를 `colors.xml`·`dimens.xml`, 화면 문구를 `strings.xml`, 버튼·입력창·탭·배지 모양을 `themes.xml`의 스타일로 모았다(1.0). 테마는 밝은 테마로 고정했다.
- **로그인**: 로고, 안내 문구, 입력 라벨을 더하고 입력창 48dp, 짙은 로그인 버튼 52dp.
- **미션 보드**: 테두리 버튼 두 개를 양 끝에, 흰 요약 배너, 파랑 테두리 알림 카드(사진 96×72dp, 파랑 "미션 생성"), 짙은 밑줄 탭과 구분선, 44dp 검색 줄, 흰 미션 카드(썸네일 150dp, 17sp 제목, 옅은 색 배지).
- **미션 상세**: 240dp 사진, 24sp 제목, 큰 배지, 초록 완료 시각, 흰 정리 대상 상자, 화면 아래쪽의 분홍 "정리 완료 인증"(카메라 아이콘)·파랑 테두리 "미션 취소". 취소 확인 창을 `dialog_cancel.xml`로 바꿨다.
- **인증 카메라**: 어두운 바탕과 상태 표시줄, 26sp 결과 표시, 흰 고리 셔터(꺼지면 회색), 일치하면 "확인했어요". 스탬프 대화상자를 `dialog_stamp.xml`(분홍 고리 체크 아이콘)로 바꿨다.
- **화면 구성도와 다르게 둔 것**
  - 글꼴: 구성도의 IBM Plex Sans KR 대신 기기 기본 글꼴을 쓴다. 한글 글꼴 파일을 앱에 넣거나 내려받는 설정을 늘리지 않으려는 것이다.
  - 로그인 화면의 색: 구성도는 교육자(파랑)·아이(분홍) 로그인을 따로 그렸지만, 로그인 전에는 역할을 모르므로 짙은 중립색 하나로 그렸다.
  - 탭 글자: 구성도는 선택된 탭만 굵게 썼지만, 탭 글자는 모두 굵게 두고 색으로 구분한다(`TabLayout`은 선택 여부로 굵기를 바꾸는 설정이 없다).
  - 인증 카메라 미리보기는 화면 전체를 채운다. 구성도의 점선 상자는 미리보기 자리를 나타낸 것이다.
  - 구성도 화면 아래의 회색 설명 글(예: "저장된 토큰이 있으면…", "AlertService가 하는 일")은 구성도를 읽는 사람을 위한 주석이라 앱에 넣지 않았다. 기기 알림 화면(교육자 2번)은 Android 시스템 알림이라 모양을 바꿀 수 없고, 제목·본문 문구는 이미 구성도와 같다.
  - "미션 보드" 돌아가기 버튼과 빈 목록 안내 문구는 요구조건에 없어 만들지 않았다(9장 제안).
- **확인**: `.\gradlew.bat assembleDebug` 통과. 에뮬레이터 화면으로는 확인하지 않았다.

---

## 11. 불필요한 부분 분석과 최적화 방안 (2026-11-26 분석, 2026-11-27 전부 반영)

현재 코드(`app/src/main/`, 빌드 설정, 리소스)를 이 설계와 대조해 필요 없는 부분과 줄일 수 있는 비용을 정리했다. 코드는 아직 설계 이전 상태다. **11.2와 11.3은 "(선택)" 항목까지 모두 채택해 11.5의 절에 반영했다.** 이 장은 그 근거 기록이다.

### 11.1 이미 설계에 반영된 정리 (확인용)

| 현재 코드 | 처리 | 근거 |
| :--- | :--- | :--- |
| `PostActivity`, `activity_post.xml`, "새로운 이미지 게시" 버튼 | 삭제 | 7.3, 요구조건 3.8 |
| `EditActivity`, `activity_edit.xml`, 상세의 "수정" 버튼 | 삭제 | 7.3, 고정된 결정 7 |
| 상세의 "삭제" 버튼, `DeletePost`, 카메라 게이트(`verifyEdit`·`verifyDelete`) | "미션 취소"(A10)로 전환 | 1.4 |
| `CameraActivity`의 전면 카메라, 3초 반복 전송, `/frame/` | 후면 + 셔터 한 장 + A8 | 1.5 |
| 고정 토큰 4곳 | `Session`·`ApiClient`로 대체 | 3장 |
| 저장공간 권한 3개(`WRITE`/`READ`/`MANAGE_EXTERNAL_STORAGE`) | 삭제 | 7.2 |
| `PostItem.text`, `created_date` 대체 처리 | 삭제 | 5.3, 5.4 |
| Activity마다 있는 `AsyncTask` 안쪽 클래스 6개 | `ApiClient` + `Background`로 통합 | 5.1 |

### 11.2 설계에 아직 없는 불필요한 부분

| # | 위치 | 현재 | 필요 없는 이유 | 방안 |
| :--- | :--- | :--- | :--- | :--- |
| 1 | `app/build.gradle.kts`, `libs.versions.toml` | `constraintlayout` 의존성 | 어떤 레이아웃도 `ConstraintLayout`을 쓰지 않는다(모두 `LinearLayout`·`FrameLayout`·`ScrollView`) | 의존성과 버전 항목 삭제. 초기 정리에서 삭제함 |
| 2 | `MainActivity.java` | `MY_PERMISSIONS_REQUEST_WRITE_EXTERNAL_STORAGE` 상수, "Download" 토스트, 상태 줄 `textView`("이미지 로드 성공!") | 상수는 어디서도 안 쓴다. 토스트와 상태 줄은 요약 배너·목록이 대신한다 | 셋 다 삭제(`activity_main.xml`의 `textView` 포함) |
| 3 | `AndroidManifest.xml`, `res/xml/backup_rules.xml`, `res/xml/data_extraction_rules.xml` | `allowBackup="true"`와 내용이 비어 있는 템플릿 규칙 2개 | 이제 토큰을 `SharedPreferences`에 저장한다(3.1). 자동 백업·기기 이전으로 토큰이 다른 곳에 복사되면, 로그아웃(기기에서만 삭제, 3.3)으로 지워지지 않는다. 백업할 데이터는 없다 | `android:allowBackup="false"`로 바꾸고 `dataExtractionRules`·`fullBackupContent` 속성과 xml 2개 삭제 |
| 4 | `res/xml/network_security_config.xml` | 모든 호스트에 평문 HTTP 허용 | 배포 서버(`SITE_URL`)는 https다. 평문이 필요한 곳은 에뮬레이터의 로컬 서버뿐이다 | `base-config`의 평문 허용을 빼고 `domain-config`로 `10.0.2.2`만 허용 |
| 5 | `res/values-night/themes.xml` | 기본 `themes.xml`과 같은 내용(주석뿐) | `Theme.Material3.DayNight`가 다크 모드를 이미 처리한다 | 파일 삭제. 초기 정리에서 삭제함 |
| 6 | `app/src/test/.../ExampleUnitTest.java`, `app/src/androidTest/.../ExampleInstrumentedTest.java`, `junit`·`ext-junit`·`espresso-core` 의존성 | 템플릿 테스트(2+2=4 등) | 이 프로젝트는 테스트를 설계하지 않는다. 빌드 때 쓸모없이 컴파일된다 | (선택) 두 파일과 테스트 의존성 삭제. 나중에 테스트를 쓸 계획이면 둔다. 초기 정리에서 삭제함 |
| 7 | `app/build/`(약 43MB), `build/` | 예전 빌드 산출물 | 소스가 아니고 `.gitignore` 대상이다. 구조가 크게 바뀌므로 옛 산출물이 남을 이유가 없다 | (선택) 구현 전에 `.\gradlew.bat clean`. 초기 정리에서 삭제함 |

남겨야 하는 것: `appcompat`, `material`(`TabLayout`·`MaterialCardView`), `recyclerview`, CameraX 3종, `activity`(`registerForActivityResult`, `appcompat`이 끌어오지만 명시해 둔다), `network_security_config.xml` 자체(로컬 개발에 필요), `proguard-rules.pro`(release 설정이 참조), 런처 아이콘.

### 11.3 실행 최적화

| # | 대상 | 현재(또는 지금 설계) | 문제 | 방안 |
| :--- | :--- | :--- | :--- | :--- |
| 1 | 목록 썸네일 메모리 | 사진을 원본 크기 `Bitmap`으로 모두 들고 있다 | 엣지 사진은 가로 640px 이하라 한 장에 약 1.2MB다. 완료 미션은 지우지 않고 쌓이고 A3는 페이지 없이 전부 주므로, `완료` 탭이 길어질수록 메모리가 선형으로 는다 | 목록 썸네일은 `BitmapFactory.Options.inSampleSize = 2`로 줄여 디코딩한다(약 0.3MB, 카드 높이 200dp에 충분). 상세 사진은 원본 그대로 |
| 2 | 목록 썸네일 재다운로드 | `onResume`·탭 전환마다 목록의 모든 사진을 다시 받는다 | 상세에서 돌아올 때마다 전부 다시 받는다. `todo`·`done` 미션의 사진은 바뀌지 않는다(덮어쓰기는 `detected`에만 있고, 보드에는 `detected`가 나오지 않는다) | `MainActivity`에 `Map<String, Bitmap>`(키는 사진 URL) 메모리 캐시를 두고 이미 받은 URL은 건너뛴다. 로그아웃하면 화면과 함께 사라진다 |
| 3 | 목록 어댑터 | 검색할 때마다 `ImageAdapter`와 `LinearLayoutManager`를 새로 만든다 | 매번 뷰를 처음부터 다시 만든다 | `onCreate`에서 한 번 만들고, 목록이 바뀌면 리스트만 바꿔 `notifyDataSetChanged()` |
| 4 | 알림 사진(4.4) | 알림이 있는 조회마다 사진을 다시 받는다 | 알림이 걸린 채로 두면 30초마다 같은 사진을 받는다(1시간이면 120번) | 계약상 덮어쓰면 `published_date`가 바뀌어 `detected_date`도 바뀐다. `AlertState.latest`의 `detected_date`와 다를 때만 다시 받는다 |

### 11.4 하지 않기로 한 것

- 썸네일을 항목별로 따로 받아 목록을 먼저 보여주는 방식, 디스크 캐시, 이미지 라이브러리(Glide 등) 도입: 11.3의 1·2로 충분하고 구조가 커진다.
- 패키지 이름(`com.cookandroid.photoviewer`)과 `rootProject.name` 변경: 동작에 영향이 없고 바꾸면 기존 설치본과 다른 앱이 된다.
- `완료` 탭 페이지 나누기: 계약이 페이지 없는 배열을 정했다. 11.3의 1·2로 메모리와 전송량을 먼저 줄인다.

### 11.5 반영한 곳

| 제안 | 반영한 절 |
| :--- | :--- |
| 11.2-1, 6 | 7.2 `app/build.gradle.kts`·`gradle/libs.versions.toml` 행, 7.3 템플릿 테스트 행과 의존성 설명 |
| 11.2-2 | 1.2 미션 보드, 7.2 `MainActivity.java`·`activity_main.xml` 행 |
| 11.2-3, 4, 5 | 7.2 `AndroidManifest.xml`·`network_security_config.xml` 행, 7.3 xml 3개 행 |
| 11.2-7 | 7장 끝의 `clean` 안내, 10장 1단계 |
| 11.3-1, 2, 3 | 1.2 미션 보드(목록 어댑터, 썸네일), 5.1 `getBitmap`, 5.4 데이터 모델, 7.2 `ImageAdapter.java` 행 |
| 11.3-4 | 4.4 서비스와 보드 화면의 결과 나누기 |
