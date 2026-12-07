# Client_System (앱 파트) 현재 구성

정리정돈 습관 게임의 Android 앱이다. 요구조건 C-1 ~ C-8을 구현한 코드(`main`의 2차 반영 시점)를 설명한다. 설계 근거는 [Client_System/DESIGN.md](../Client_System/DESIGN.md)에 있다.

## 1. 역할

- 교육자와 아이가 같은 앱을 쓰고, 로그인한 계정의 역할(A9의 `role`)로 화면이 나뉜다.
- **교육자**: 앱을 닫아도 30초마다 알림을 확인해 푸시 알림을 받고, 알림 카드에서 미션을 만들고, 진행 중인 미션을 취소한다.
- **아이**: 미션 보드에서 할 일을 보고, 후면 카메라로 사진 한 장을 찍어 정리 완료를 인증한다.
- 판정은 서버가 한다. 앱은 사진을 보내고 결과를 표시하기만 한다.

## 2. 기술 스택과 설정

- Java 11, `minSdk 33`, `targetSdk 36`, AGP `9.0.1` ([app/build.gradle.kts](../Client_System/app/build.gradle.kts))
- 의존성: `appcompat`, `material`(TabLayout, MaterialCardView), `activity`, `recyclerview`, CameraX(`camera2`, `lifecycle`, `view`) ([libs.versions.toml](../Client_System/gradle/libs.versions.toml))
- 네트워크: `HttpURLConnection` + `org.json`. `AsyncTask`는 쓰지 않는다
- [AndroidManifest.xml](../Client_System/app/src/main/AndroidManifest.xml)
  - 권한: `INTERNET`, `CAMERA`, `POST_NOTIFICATIONS`, `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_SPECIAL_USE`
  - LAUNCHER는 `LoginActivity`, `MainActivity`는 `singleTop`
  - `AlertService`는 `foregroundServiceType="specialUse"`
  - `allowBackup="false"`: 저장한 토큰이 백업으로 기기 밖에 복사되지 않게 한다
- [network_security_config.xml](../Client_System/app/src/main/res/xml/network_security_config.xml): 평문 HTTP는 에뮬레이터의 로컬 서버(`10.0.2.2`)만 허용한다
- [ApiConfig.java](../Client_System/app/src/main/java/com/cookandroid/photoviewer/ApiConfig.java)
  - `SITE_URL`: 지금은 `http://10.0.2.2:8000`(에뮬레이터 + 로컬 서버). 배포 서버 주소는 주석으로 두고 바꿔 쓴다
  - `ALERT_INTERVAL_MS = 30_000`, `TIMEOUT_MS = 10_000`, `PHOTO_MAX_SIDE = 640`, `PHOTO_JPEG_QUALITY = 85`

## 3. 클래스 구성 (`app/src/main/java/com/cookandroid/photoviewer/`)

| 구분 | 클래스 | 하는 일 |
| :--- | :--- | :--- |
| 화면 | `LoginActivity` | 아이디·비밀번호로 A1. 저장된 토큰이 있으면 바로 보드로 간다 |
| 화면 | `MainActivity` | 미션 보드: 새로고침·로그아웃, 요약 배너, 알림 카드, `할 일`/`완료` 탭, 제목 검색, 미션 목록 |
| 화면 | `DetailActivity` | 미션 상세: 사진, 제목, 상태 배지, 날짜, 정리 대상, 완료 시각, 역할별 버튼 |
| 화면 | `CameraActivity` | 인증 카메라: 후면 미리보기, 셔터, 결과 표시, 스탬프 대화상자 |
| 알림 | `AlertService` | 포그라운드 서비스. 30초마다(또는 "지금 조회" 요청 때) A6을 부른다 |
| 알림 | `AlertState` | 서비스와 보드가 나눠 쓰는 마지막 알림(`latest`)과 "직전에 알림이 있었는지"(`hadAlert`) |
| 알림 | `AlertNotifier` | 알림 채널 두 개, 푸시 알림 표시·삭제, 서비스 상시 알림 |
| 공통 | `ApiClient` | A1, A3, A4, A6 ~ A10 요청. A1을 뺀 모든 요청(사진 내려받기 포함)에 `Authorization: Token` |
| 공통 | `Background` | 스레드 풀에서 요청하고 결과를 메인 스레드로 넘긴다. 실패하면 토스트 |
| 공통 | `Session` | `SharedPreferences`에 토큰과 역할 저장·삭제 |
| 공통 | `Labels` | 기본 12종의 한글 종류명, "책 2개, 컵 1개"·"책 2/2, 컵 0/1" 문구, 상태 배지, 시각 표시(`MM-dd HH:mm`, 서울 시간) |
| 모델 | `PostItem`, `AlertItem` | Post 한 건, 알림 한 건 |
| 목록 | `ImageAdapter` | 미션 카드(썸네일, 제목, 상태 배지, 날짜) |

- 레이아웃: `activity_login`, `activity_main`, `item_image`, `activity_detail`, `activity_camera`
- 상태 배지 배경: `bg_badge_todo`(주황), `bg_badge_done`(초록), `bg_badge_detected`(회색)
- 옛 `PostActivity`(수동 게시), `EditActivity`(수정), 고정 토큰, `/frame/` 반복 전송은 없앴다.

## 4. 화면별 동작

### 4.1 로그인과 로그아웃 (C-1)
- 로그인하면 토큰을 저장하고 보드로 간다. 역할은 보드가 A9로 받아 저장한다.
- 로그아웃은 확인 없이 바로 한다. 순서는 알림 서비스 중지 → 앱 알림 모두 삭제 → 알림 기록 초기화 → 토큰·역할 삭제 → 로그인 화면(작업 스택 비움)이다.

### 4.2 미션 보드 (C-1 ~ C-6)
- 화면에 들어올 때(`onResume`), 탭을 바꿀 때, 새로고침, 미션 생성 뒤에 A9(요약 배너)와 A3(현재 탭 목록)를 다시 부른다.
- 요약 배너: "남은 미션 N건 · 오늘 스탬프 N개 · 누적 N개"
- 탭: `할 일` = `?status=todo`, `완료` = `?status=done`. 감지 기록은 보드에 나오지 않는다.
- 검색: 받아 둔 목록을 제목으로 거른다(대소문자 무시).
- 썸네일은 절반 크기로 디코딩하고, URL별로 메모리에 두어 다시 받지 않는다.
- **교육자만**:
  - 알림 서비스를 시작하고, 보드에 들어올 때마다 서비스에 "지금 조회"를 요청한다.
  - 알림이 있으면 알림 카드를 보여 준다: 사진, "물건 N개가 쌓였어요", 정리 대상, 감지 시각, "미션 생성"
  - "미션 생성" → A7 → 카드와 푸시 알림을 지우고 `할 일` 탭으로 간다.

### 4.3 알림 (C-2, C-3)
- `AlertService`는 앱 화면을 닫아도 돈다. 기기 설정에서 강제 종료하거나 재부팅하면 멈추고, 교육자가 앱을 다시 열면 다시 시작한다.
- 새 알림은 `post_id`가 아니라 "직전 조회에는 알림이 없었고 이번에는 있다"로 판단한다.
- 푸시 알림: 채널 `clutter_alert`("정리 알림"), 제목 "물건 N개가 쌓였어요", 본문 "책 2개, 컵 1개 · 눌러서 미션을 만들어 보세요". 누르면 보드가 열린다.
- 상시 알림: 채널 `alert_service`, "정리 알림을 받는 중이에요"
- 알림 사진은 `detected_date`가 바뀔 때만 다시 받는다.

### 4.4 미션 상세 (C-7)
- `id`만 넘겨받아 A4로 다시 그린다. 카메라에서 돌아올 때도 다시 부른다.
- 정리 대상은 한글 종류명으로 보여 준다(12종 밖은 영문 그대로). 본문(`text`)은 보여 주지 않는다.
- `done`이면 "완료 MM-dd HH:mm"을 붙인다.
- 버튼은 `todo` 미션에만 있다.
  - 아이: "정리 완료 인증" → 인증 카메라
  - 교육자: "미션 취소" → 확인 창("이 미션을 취소할까요? 스탬프는 주지 않아요") → A10 → 보드로 돌아감

### 4.5 인증 카메라 (C-8)
- 후면 카메라 미리보기를 계속 보여 준다. 처음에는 "정리 대상: 책 2개, 컵 1개"를 표시한다.
- 셔터("찍기")를 누를 때만 미리보기 화면을 한 장 가져와(긴 변 640px, JPEG 85) A8로 보낸다. 자동 반복 전송은 없고, 요청 중에는 셔터가 꺼진다.
- 부족하면 "책 2/2, 컵 0/1"과 "모두 한 화면에 담고 다시 찍어 보세요"를 보여 주고 셔터를 다시 켠다.
- 일치하면 "정리 완료! 스탬프 N개를 받았어요" 대화상자를 띄우고, 확인을 누르면 닫혀 상세로 돌아간다.

## 5. 빌드

```powershell
.\gradlew.bat assembleDebug
```

- `Client_System/`에서 실행한다. 결과는 `app/build/outputs/apk/debug/app-debug.apk`다.
- 에뮬레이터 확인은 로컬 서버(`10.0.2.2:8000`)로, 실기기 확인은 `SITE_URL`을 배포 서버로 바꿔서 한다.
- 화면 구성도 원본은 `design/project/`, UI 흐름도 원본은 `ui_flow.html`에 있다.
