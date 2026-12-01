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
- 교육자는 진행 중인 미션 취소 가능 (스탬프 없음)
- 미션이 진행 중인 동안에는 알림 없음

---

## 3. 구성

### 3.1 파트

| 파트 | 폴더 | 기술 | 역할 |
| :--- | :--- | :--- | :--- |
| 엣지 | `YOLOv5/` | YOLOv5 (`yolov5s.pt`), OpenCV, requests | 카메라 영상에서 물건 검출, 개수 변화 감지, 서버 게시 |
| 서버 | `PhotoBlogServer/` | Django 6.1, DRF 3.18, OpenCV DNN (`yolov5s.onnx`), SQLite | 토큰 인증, 역할 권한, 가정별 기록, 알림, 미션, 완료 판정, 스탬프 집계 |
| 앱 | `PhotoViewer/` | Android (Java 11, minSdk 33), CameraX | 로그인, 미션 보드, 알림 카드, 인증 카메라 |

### 3.2 계정 역할

| 역할 | 사용하는 곳 | 하는 일 |
| :--- | :--- | :--- |
| 교육자 | 앱 | 알림 확인, 미션 생성·취소, 결과 확인 |
| 아이 | 앱 | 미션 확인, 사진 인증, 스탬프 획득 |
| 엣지 | 엣지 PC | 감지 기록 게시 (사람이 쓰지 않는 계정) |
| 운영자 | 웹 관리자 페이지 | 가정·계정 생성, 모든 가정의 기록 관리 |

---

## 4. 구성도

```mermaid
flowchart LR
    CAM["카메라"] -->|영상| EDGE["엣지<br/>YOLOv5"]
    EDGE -->|"사진 + 종류별 개수 게시"| SERVER["서버<br/>Django + DRF"]
    APP["앱<br/>PhotoViewer"] -->|"목록 · 알림 · 미션 · 사진 인증"| SERVER
    EDU(["교육자"]) --> APP
    KID(["아이"]) --> APP
    OPS(["운영자"]) -->|"관리자 페이지"| SERVER
```

- 엣지 → 서버: 토큰 발급 후 구성이 바뀔 때마다 감지 기록 게시
- 앱 → 서버: 토큰 인증, 계정 역할(교육자 · 아이)에 맞는 기능만 사용
- 운영자 → 서버: 브라우저로 관리자 페이지 접속

---

## 5. 폴더 구조

```text
photoblog/
├── PhotoBlogServer/        서버 (Django 프로젝트)
├── PhotoViewer/            앱 (Android Gradle 프로젝트)
├── YOLOv5/
│   └── yolov5/             엣지 (Ultralytics YOLOv5 + changedetection.py)
├── docs/                   설계 문서
└── requirements.txt        서버 의존성
```

---

## 6. 실행 방법

> 현재 코드는 이전 버전(침입 기록용). **(구현 후)** 표시 단계는 설계 반영 뒤 사용 가능

실행 순서: 서버 → 가정과 계정 → 엣지 → 앱

### 6.1 서버

루트(`photoblog/`)에서 실행

```powershell
venv\Scripts\activate
pip install -r requirements.txt
cd PhotoBlogServer
python manage.py migrate
python manage.py createsuperuser
python manage.py runserver
```

- `createsuperuser`로 만든 계정 = 운영자 계정
- 로컬 주소: `http://127.0.0.1:8000`
- 실기기나 다른 PC에서 접속할 때는 배포 서버 사용

### 6.2 가정과 계정 만들기 **(구현 후)**

1. `http://127.0.0.1:8000/admin/`에 운영자 계정으로 로그인
2. **사용자 추가** 3회: 교육자 · 아이 · 엣지 계정
   - 스태프 권한, 최상위 사용자 권한은 끈 상태로 둠
3. **가정 추가**: 가정 이름 입력 → 아래 세 줄에 2번의 계정과 역할 지정 → 저장

- 가정 하나에 역할마다 계정 하나만 가능
- 토큰은 각 계정이 로그인할 때 자동 발급 (운영자가 따로 전달할 필요 없음)

### 6.3 엣지 **(구현 후)**

`YOLOv5/yolov5/`에서 실행

```powershell
venv\Scripts\activate
copy edge_config.example.json edge_config.json
python detect.py --source 0
```

- `edge_config.json`에 채울 값

  | 키 | 내용 |
  | :--- | :--- |
  | `host` | 서버 주소 (끝에 `/` 없음) |
  | `username`, `password` | 그 가정의 엣지 계정 |
  | `roi` | 감시 영역 `[왼쪽, 위, 오른쪽, 아래]`, 화면 비율 0 ~ 1 |
  | `allowed_classes` | 셀 물건 종류 (기본 12종, 보통 그대로 둠) |
  | `leave_delay_sec` | 사람이 떠난 뒤 기다리는 시간 (기본 10초) |

- 감시 영역 정하기: 미리보기 창의 초록 사각형이 바닥만 감싸도록 `roi` 조정 후 다시 실행
- 웹캠 1대 기준 (`--source 0`)
- 사진·영상은 엣지 PC에 저장되지 않음
- `edge_config.json`은 계정이 들어가므로 공유·커밋 금지

### 6.4 앱

`PhotoViewer/`에서 빌드 (또는 Android Studio로 폴더 열기)

```powershell
.\gradlew.bat assembleDebug
```

- 서버 주소: [ApiConfig.java](PhotoViewer/app/src/main/java/com/cookandroid/photoviewer/ApiConfig.java)의 `SITE_URL`
  - 에뮬레이터 + 로컬 서버: `http://10.0.2.2:8000`
  - 실기기: 배포 서버 주소
- Android 13 이상
- 실행 후 교육자 또는 아이 계정으로 로그인 **(구현 후)**
- 교육자 기기는 알림 표시 권한 허용 필요 (푸시 알림)
- 기기 하나를 함께 쓸 때는 미션 보드의 로그아웃으로 계정 전환 **(구현 후)**
