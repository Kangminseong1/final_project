# 정리정돈 습관 게임 — 컴포넌트 다이어그램

프로젝트 전체를 이루는 컴포넌트와 그 사이의 인터페이스를 그린 문서다. 기준은 아래 문서이며, 다르면 아래 문서를 따른다.

- 요구조건: [idea4_requirements.md](idea4_requirements.md)
- 인터페이스 계약(API A1 ~ A10): [../CLAUDE.md](../CLAUDE.md)
- 세부 설계: [서버](../Service_System/DESIGN.md) · [앱](../Client_System/DESIGN.md) · [엣지](../Edge_System/DESIGN.md)

동작 순서와 게시물 상태는 [system_diagram.md](system_diagram.md)에 있다.

---

## 1. 전체 구성

서버 한 대를 여러 가정이 함께 쓴다. 한 가정에는 엣지 카메라 한 대, 교육자 앱, 아이 앱이 있다. 운영자는 서버 관리 화면으로 서버를 관리하고, 관리자 페이지로 가정과 계정을 만든다. 교육자와 아이는 웹을 쓰지 않는다.

```mermaid
flowchart LR
    subgraph family["가정 (여러 개)"]
        direction TB
        CAM["웹캠"]
        EDGE["엣지 시스템<br/>YOLOv5 PC"]
        EDU_APP["교육자 앱<br/>Android"]
        KID_APP["아이 앱<br/>Android"]
        CAM --> EDGE
    end

    subgraph cloud["서비스 시스템 (서버 한 대)"]
        direction TB
        API["REST API<br/>A1 ~ A10"]
        WEB["서버 관리 화면<br/>운영자 전용"]
        ADMIN["관리자 페이지"]
        STORE[("DB · 사진 저장소")]
        API --> STORE
        WEB --> STORE
        ADMIN --> STORE
    end

    OPERATOR(["운영자"])

    EDGE -->|"A1 · A2"| API
    EDU_APP -->|"A1 · A3 · A4 · A6 · A7 · A9 · A10"| API
    KID_APP -->|"A1 · A3 · A4 · A8 · A9"| API
    OPERATOR -->|"서버 관리"| WEB
    OPERATOR -->|"가정·계정 생성"| ADMIN
```

---

## 2. 컴포넌트 상세

시스템마다 안쪽 컴포넌트를 나눠 그린다. 시스템 묶음 밖의 상자는 그 시스템과 맞닿는 바깥 요소다. 서버 안의 화살표는 "불러온다(import)"이고, 점선은 필요할 때만 쓰는 연결이다.

### 2.1 엣지 시스템

```mermaid
flowchart LR
    CAM["웹캠"]

    subgraph EDGE["엣지 시스템 · Edge_System (YOLOv5)"]
        direction LR
        E_CFG[/"edge_config.json<br/>서버 주소 · 엣지 계정<br/>허용 목록 · 감시 영역 · 대기 시간"/]
        E_DETECT["detect.py<br/>yolov5s.pt<br/>COCO 80종 검출<br/>미리보기에 감시 영역 표시"]
        E_CD["ChangeDetection<br/>① 사람 보류 · 대기 10초<br/>② 감시 영역 안 허용 목록 집계<br/>③ 직전 구성과 비교<br/>④ 감시 영역만큼 사진 자르기 · 전송"]
        E_DETECT -->|"프레임별 검출 결과 · 원본"| E_CD
        E_CFG --> E_CD
    end

    SRV["서비스 시스템<br/>REST API"]

    CAM -->|"영상"| E_DETECT
    E_CD -->|"A1 토큰 발급"| SRV
    E_CD -->|"A2 감시 영역 사진 + targets"| SRV
```

### 2.2 서비스 시스템

입구는 들어오는 쪽별로, 규칙은 다루는 대상(감지 기록, 미션)별로 나뉜다. 규칙 모듈끼리는 서로 부르지 않고, 함께 쓰는 조회는 `scope.py`에 둔다.

```mermaid
flowchart TB
    EDGE_C["엣지"]
    APP_C["앱"]
    OPERATOR(["운영자 브라우저"])

    subgraph SERVER["서비스 시스템 · Django + DRF"]
        direction TB
        subgraph L_ROUTE["경로"]
            S_URLS["mysite/urls · blog/urls<br/>A1 토큰 발급 뷰 포함"]
            S_API_URLS["api/urls.py"]
        end
        subgraph L_ENTRY["입구"]
            S_POSTS["api/posts.py<br/>게시물 · A2 · A3 · A4"]
            S_BOARD["api/board.py<br/>보드 조회 · A6 · A9"]
            S_MISSIONS_API["api/missions.py<br/>미션 생명주기 · A7 · A8 · A10"]
            S_WEB["web.py<br/>서버 관리 화면 · 운영자"]
            S_ADMIN["admin.py<br/>관리자 페이지 · 운영자"]
        end
        subgraph L_API_COMMON["API 공통"]
            S_SER["api/serializers.py<br/>Post ↔ JSON"]
            S_PERM["api/permissions.py<br/>역할 검사"]
        end
        subgraph L_RULE["규칙"]
            S_DETECTIONS["services/detections.py<br/>덮어쓰기 · 알림 판단"]
            S_MISSIONS["services/missions.py<br/>생성 · 완료 · 취소 · 요약"]
            S_DET["detection.py<br/>판정 엔진 · yolov5s.onnx"]
        end
        subgraph L_COMMON["공통"]
            S_SCOPE["scope.py<br/>가정 · 역할 · 가정 범위 조회"]
        end
        subgraph L_DATA["데이터"]
            S_MODELS["models.py<br/>Family · Profile · Post"]
            S_DB[("SQLite")]
            S_MEDIA[("media/ 사진")]
        end

        S_URLS --> S_API_URLS
        S_URLS --> S_WEB
        S_URLS --> S_ADMIN
        S_API_URLS --> S_POSTS
        S_API_URLS --> S_BOARD
        S_API_URLS --> S_MISSIONS_API

        S_POSTS --> S_DETECTIONS
        S_BOARD --> S_DETECTIONS
        S_BOARD --> S_MISSIONS
        S_MISSIONS_API --> S_MISSIONS

        S_POSTS --> S_SER
        S_BOARD --> S_SER
        S_MISSIONS_API --> S_SER
        S_POSTS --> S_PERM
        S_BOARD --> S_PERM
        S_MISSIONS_API --> S_PERM
        S_POSTS --> S_SCOPE
        S_BOARD --> S_SCOPE
        S_MISSIONS_API --> S_SCOPE

        S_WEB --> S_MODELS
        S_PERM --> S_SCOPE
        S_DETECTIONS --> S_SCOPE
        S_MISSIONS --> S_SCOPE
        S_MISSIONS -.->|"A8 판정 때만"| S_DET

        S_DETECTIONS --> S_MODELS
        S_MISSIONS --> S_MODELS
        S_SCOPE --> S_MODELS
        S_SER --> S_MODELS
        S_ADMIN --> S_MODELS
        S_MODELS --> S_DB
        S_MODELS --> S_MEDIA
    end

    EDGE_C -->|"A1 · A2"| S_URLS
    APP_C -->|"A1 · A3 · A4 · A6 ~ A10"| S_URLS
    APP_C -.->|"사진 내려받기"| S_MEDIA
    OPERATOR --> S_URLS
```

화살표는 한 방향(경로 → 입구 → 규칙 → 공통 → 데이터)이고, 상태를 바꾸는 일은 규칙 모듈에서만 한다. 더 자세한 의존 규칙은 [서버 설계서](../Service_System/DESIGN.md) 6.2절에 있다.

### 2.3 클라이언트 시스템

```mermaid
flowchart TB
    EDU(["교육자"])
    KID(["아이"])

    subgraph APP["클라이언트 시스템 · Client_System (Android)"]
        direction TB
        subgraph L_SCREEN["화면"]
            C_LOGIN["LoginActivity<br/>로그인"]
            C_MAIN["MainActivity<br/>미션 보드 · 알림 카드<br/>요약 배너 · 로그아웃"]
            C_DETAIL["DetailActivity<br/>상세 · 인증(아이) · 취소(교육자)"]
            C_CAMERA["CameraActivity<br/>후면 카메라 · 셔터"]
        end
        subgraph L_ALERT["알림 (교육자)"]
            C_SERVICE["AlertService<br/>포그라운드 서비스 · 30초 조회"]
            C_STATE["AlertState<br/>알림 결과 공유"]
            C_NOTI["AlertNotifier<br/>푸시 알림 · 상시 알림"]
        end
        subgraph L_COMMON["공통"]
            C_API["ApiClient · Background<br/>HTTP · 스레드"]
            C_SESSION["Session<br/>토큰 · 역할"]
            C_LABELS["Labels<br/>한글 종류명 · 문구"]
        end

        C_LOGIN --> C_MAIN
        C_MAIN --> C_DETAIL
        C_DETAIL --> C_CAMERA
        C_MAIN -->|"교육자일 때 시작<br/>로그아웃 때 멈춤"| C_SERVICE
        C_SERVICE --> C_STATE
        C_STATE -.->|"리스너"| C_MAIN
        C_SERVICE --> C_NOTI
        C_NOTI -.->|"누르면 열림"| C_MAIN
        L_SCREEN -->|"모든 요청"| C_API
        L_SCREEN -->|"문구"| C_LABELS
        C_SERVICE --> C_API
        C_API --> C_SESSION
    end

    SRV["서비스 시스템<br/>REST API · media/"]

    EDU --> C_LOGIN
    KID --> C_LOGIN
    C_API -->|"A1 · A3 · A4 · A6 ~ A10 · 사진"| SRV
```

"화면" 묶음에서 나가는 화살표는 화면 네 개 모두에 해당한다. 화면은 모두 `ApiClient`로 요청하고, 종류명과 결과 문구는 `Labels`로 만든다.

---

## 3. 컴포넌트 목록

### 3.1 엣지 시스템

| 컴포넌트 | 맡는 일 | 요구조건 |
| :--- | :--- | :--- |
| `detect.py` | 웹캠 영상에서 COCO 80종을 검출하고, 프레임마다 검출 결과와 원본을 넘긴다. 영상·사진 저장은 끈다. | E-1, E-8 |
| `ChangeDetection` | 사람이 보이면 보류하고 떠난 뒤 대기 시간을 지킨다. 감시 영역 안의 허용 목록 물건을 세어 직전 구성과 다르면 감시 영역만큼 자른 사진과 함께 게시한다. | E-2 ~ E-8 |
| `edge_config.json` | 서버 주소, 엣지 계정, 허용 목록, 감시 영역, 대기 시간 | E-2, E-6, E-7 |

### 3.2 서비스 시스템

| 컴포넌트 | 맡는 일 | 요구조건 |
| :--- | :--- | :--- |
| 경로 (`blog/urls`, `api/urls`) | 웹 경로와 API 경로를 묶는다. A1은 DRF 토큰 발급 뷰를 그대로 쓴다. | S-2 |
| `api/posts.py` | 게시물: A2 감지 기록 게시, A3 목록, A4 상세. 같은 `/api_root/Post/` 경로를 쓴다. | S-4, S-7 |
| `api/board.py` | 미션 보드가 주기적으로 읽는 상태: A6 알림, A9 요약 | S-5, S-9 |
| `api/missions.py` | 미션 생명주기: A7 생성, A8 완료, A10 취소 | S-6, S-8, S-11 |
| `api/serializers.py` | Post와 JSON 사이의 변환, A2 입력 검사 | S-3, S-7 |
| `api/permissions.py` | 역할별 사용 검사(엣지·교육자·아이) | S-1 |
| `web.py` | 운영자 전용 서버 관리 화면(기존 웹 블로그). 모든 가정을 다루며 화면 구성은 나중에 정한다. | S-10 |
| `admin.py` | 운영자 전용. 가정과 계정 세 개를 만들고 모든 기록을 관리한다. | S-10, S-12 |
| `services/detections.py` | 감지 기록 규칙: 가정의 감지 기록 한 건 덮어쓰기(A2), 알림 판단(A6, 기준 합계 3) | S-4, S-5, S-13 |
| `services/missions.py` | 미션 규칙: 생성(A7), 완료 판정(A8), 취소(A10), 남은 미션 수·스탬프(A9) | S-6, S-8, S-9, S-11, S-13 |
| `detection.py` | 판정 엔진. 아이가 찍은 사진 한 장의 종류별 개수를 센다. 완료 판정 때만 불린다. | S-8 |
| `scope.py` | 계정에서 가정과 역할을 구하고, 여러 규칙이 함께 쓰는 조회(가정 범위 목록, 현재 감지 기록, 진행 중인 미션)를 둔다. API 입구와 규칙 모듈이 함께 쓴다. 운영자용 웹과 관리자 페이지는 모든 가정을 다루므로 쓰지 않는다. | S-1, S-13 |
| `models.py` | `Family`(가정), `Profile`(계정의 가정·역할), `Post`(감지 기록·미션) | S-3, S-12, S-13 |
| SQLite, `media/` | 데이터와 사진 저장 | — |

### 3.3 클라이언트 시스템

| 컴포넌트 | 맡는 일 | 요구조건 |
| :--- | :--- | :--- |
| `LoginActivity` | 로그인. 저장된 토큰이 있으면 바로 미션 보드로 간다. | C-1 |
| `MainActivity` | 미션 보드: 요약 배너, 할 일·완료 탭, 검색, 알림 카드(교육자), 로그아웃 | C-1 ~ C-6 |
| `DetailActivity` | 미션 상세. 아이는 정리 완료 인증, 교육자는 미션 취소 | C-7 |
| `CameraActivity` | 후면 카메라와 셔터. 사진 한 장을 보내고 판정 결과를 보여준다. | C-8 |
| `AlertService` | 교육자 기기에서 앱을 닫아도 30초마다 알림을 조회하는 포그라운드 서비스 | C-2 |
| `AlertState` | 서비스가 받은 알림 결과를 미션 보드와 나누는 공유 객체 | C-2, C-3 |
| `AlertNotifier` | 푸시 알림과 서비스 상시 알림 | C-2 |
| `Session` | 토큰과 역할 저장 | C-1 |
| `ApiClient`, `Background` | 모든 HTTP 요청(토큰 자동 첨부)과 백그라운드 실행 | C-1 ~ C-8 |
| `Labels` | 종류명 한글화, 정리 대상·진행·상태 문구 | C-3, C-7, C-8 |
| `ImageAdapter`, `PostItem`, `AlertItem` | 미션 카드 목록(썸네일·제목·상태 배지·날짜), Post 한 건과 알림 한 건의 앱 쪽 모델 | C-3, C-4 |

---

## 4. 인터페이스

시스템 사이의 인터페이스는 모두 서버의 REST API다. 모든 요청은 요청한 계정의 가정 안에서만 처리된다.

| 번호 | 인터페이스 | 제공 | 사용 | 역할 |
| :--- | :--- | :--- | :--- | :--- |
| A1 | `POST /api-token-auth/` | 경로(DRF 토큰 뷰) | `ChangeDetection`, `ApiClient` | 모두 |
| A2 | `POST /api_root/Post/` | `api/posts` → `services/detections.save_detection` | `ChangeDetection` | 엣지 |
| A3 | `GET /api_root/Post/?status=` | `api/posts` → `scope.posts_of` | `MainActivity` | 교육자, 아이 |
| A4 | `GET /api_root/Post/<id>/` | `api/posts` → `scope.posts_of` | `DetailActivity` | 교육자, 아이 |
| A6 | `GET /api_root/alert/` | `api/board` → `services/detections.current_alert` | `AlertService` | 교육자 |
| A7 | `POST /api_root/mission/` | `api/missions` → `services/missions.create_mission` | `MainActivity`(알림 카드) | 교육자 |
| A8 | `POST /api_root/Post/<id>/complete/` | `api/missions` → `services/missions.complete_mission` → `detection` | `CameraActivity` | 아이 |
| A9 | `GET /api_root/summary/` | `api/board` → `services/missions.summary_of` | `MainActivity` | 교육자, 아이 |
| A10 | `POST /api_root/Post/<id>/cancel/` | `api/missions` → `services/missions.cancel_mission` | `DetailActivity` | 교육자 |

A5는 없앤 번호다. 사진은 Post의 `image` 주소로 `media/`에서 내려받는다.
