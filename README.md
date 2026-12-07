# 정리정돈 습관 게임

엣지 카메라 · 서버 · Android 앱으로 이뤄진 아이 정리 습관 서비스

---

## 1. 소개

- 카메라가 바닥·책상 위에 어질러진 물건을 종류별로 셈
- 물건이 합쳐서 3개 이상 쌓이면 교육자 앱에 알림
- 교육자가 "미션 생성"을 누르면 그 시점의 물건 구성이 정리 미션이 됨
- 아이가 물건을 모아 사진 한 장으로 인증하면 서버가 판정하고 스탬프 지급
- 서버 하나로 여러 가정을 나눠 관리 (가정마다 교육자 1명 · 아이 1명 · 카메라 1대)

---

## 2. 동작 흐름

| 단계 | 주체 | 내용 |
| :---: | :--- | :--- |
| 1. 감지 | 엣지 | 사람이 화면을 떠나고 10초 뒤, 감시 영역 안 물건 구성이 바뀌었으면 사진과 종류별 개수를 서버에 게시 |
| 2. 알림 | 서버 → 교육자 앱 | 물건 합계가 3개 이상이고 진행 중인 미션이 없으면 알림. 앱을 닫아 두어도 푸시 알림 |
| 3. 미션 생성 | 교육자 | "미션 생성" → 그 시점의 최신 구성이 정리 대상 |
| 4. 인증 | 아이 | 정리 대상을 한 화면에 모아 셔터 → 서버가 사진 한 장의 종류별 개수로 판정 |
| 5. 보상 | 서버 | 통과 시 미션 완료, 스탬프 +1 |

- 판정에서 부족하면 "책 2/2, 컵 0/1"처럼 표시하고 다시 찍기 가능
- 교육자는 진행 중인 미션 취소 가능

---

## 3. 구성

### 3.1 파트

| 파트 | 폴더 | 기술 | 역할 |
| :--- | :--- | :--- | :--- |
| 엣지 | `Edge_System/` | YOLOv5 (`yolov5s.pt`), OpenCV, requests | 카메라 영상에서 물건 검출, 개수 변화 감지, 서버 게시 |
| 서버 | `Service_System/` | Django 6.1, DRF 3.18, OpenCV DNN (`yolov5s.onnx`), SQLite | 토큰 인증, 역할 권한, 가정별 기록, 알림, 미션, 완료 판정, 스탬프 집계 |
| 앱 | `Client_System/` | Android (Java 11, minSdk 33), CameraX | 로그인, 미션 보드, 알림 카드, 인증 카메라 |

### 3.2 계정 역할

| 역할 | 사용하는 곳 | 하는 일 |
| :--- | :--- | :--- |
| 교육자 | 앱 | 알림 확인, 미션 생성·취소, 결과 확인 |
| 아이 | 앱 | 미션 확인, 사진 인증, 스탬프 획득 |
| 엣지 | 엣지 PC | 감지 기록 게시 (사람이 쓰지 않는 계정) |
| 운영자 | 웹 관리자 페이지 | 가정·계정 생성, 모든 가정의 기록 관리 |

---

## 4. 실행 방법

### 4.1 접속 정보

- 서버 주소: `https://alstjde241.pythonanywhere.com`
- 계정: `url.txt`

| 계정 | 쓰는 곳 |
| :--- | :--- |
| 관리자 | 브라우저로 웹 관리 화면 접속 |
| 교육자, 아이 | 앱 로그인 |
| 엣지 | 엣지 PC의 `edge_config.json` |

### 4.2 환경변수

아래는 배포 서버에 이미 설정되어 있는 이름이다. 엣지는 `edge_config.json`, 앱은 `ApiConfig.java`로 설정한다.

| 이름 | 쓰는 곳 | 내용 |
| :--- | :--- | :--- |
| `DJANGO_SECRET_KEY` | 서버 | Django 비밀 키. 배포 서버에서는 필수 |
| `DJANGO_DEBUG` | 서버 | `1`이면 개발 모드. 배포 서버에는 넣지 않음 |

### 4.3 웹 관리 화면

1. 브라우저로 `https://alstjde241.pythonanywhere.com/admin/` 접속 → 관리자 계정으로 로그인
2. `https://alstjde241.pythonanywhere.com/` 접속 → 모든 가정의 감지 기록과 미션 목록 확인

### 4.4 엣지

웹캠이 달린 PC에서 `Edge_System/yolov5/`로 이동해 실행

```powershell
python -m venv venv
venv\Scripts\activate
pip install -r requirements.txt
copy edge_config.example.json edge_config.json
python detect.py --source 0
```

- `edge_config.json`에 채울 값

  | 키 | 내용 |
  | :--- | :--- |
  | `host` | `https://alstjde241.pythonanywhere.com` |
  | `username`, `password` | 엣지 계정 |
  | `roi` | 감시 영역 `[왼쪽, 위, 오른쪽, 아래]`, 화면 비율 0 ~ 1 |
  | `allowed_classes` | 셀 물건 종류 (기본 12종, 그대로 둠) |
  | `leave_delay_sec` | 사람이 떠난 뒤 기다리는 시간 (기본 10초) |

- 감시 영역 정하기: 미리보기 창의 초록 사각형이 바닥만 감싸도록 `roi` 조정 후 다시 실행
- 웹캠 1대 기준 (`--source 0`)
- 사진·영상은 엣지 PC에 저장되지 않음
- `edge_config.json`은 계정이 들어가므로 공유·커밋 금지

### 4.5 앱

1. [ApiConfig.java](Client_System/app/src/main/java/com/cookandroid/photoviewer/ApiConfig.java)의 `SITE_URL`을 배포 서버 주소로 바꿈 (주석 처리된 줄을 살리고 `10.0.2.2` 줄을 주석 처리)
2. `Client_System/`에서 빌드 후 설치 (또는 Android Studio로 폴더를 열어 실행)

```powershell
.\gradlew.bat assembleDebug
adb install app\build\outputs\apk\debug\app-debug.apk
```

- Android 13 이상
- 교육자 또는 아이 계정으로 로그인 (화면은 계정 역할에 따라 나뉨)
- 교육자 기기는 알림 표시 권한 허용 필요 (푸시 알림)
- 기기 하나를 함께 쓸 때는 미션 보드의 로그아웃으로 계정 전환

### 4.6 테스트 순서

1. 엣지 실행 → 감시 영역에 정리 대상 물건을 합쳐서 3개 이상 놓고 화면 밖으로 나감
2. 10초 뒤 엣지가 서버에 게시 → 교육자 앱에 알림 카드와 푸시 알림
3. 교육자 앱에서 "미션 생성"
4. 아이 앱에서 미션을 열고 정리 대상을 한 화면에 모아 셔터
5. 판정 통과 시 미션 완료, 스탬프 +1 (부족하면 "책 2/2, 컵 0/1"처럼 표시되고 다시 찍기 가능)
6. 웹 관리 화면에서 감지 기록과 완료된 미션 확인


### 4.7 참고

- 클라이언트 그룹은 Family A,B로 나뉘며 그룹 전환 시 엣지의 edge_config.json 파일도 그룹에 맞는 계정으로 수정한 뒤 실행
- 예: Family A의 엣지 계정으로 서버로 보내면 Family B의 교육자, 아이 계정에는 해당 게시글이 보이지 않음
