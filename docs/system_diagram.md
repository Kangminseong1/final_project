# 정리정돈 습관 게임 — 시스템 구성도

요구조건은 [idea4_requirements.md](idea4_requirements.md), API 번호(A1 ~ A10)는 [../CLAUDE.md](../CLAUDE.md)의 "인터페이스 계약"을 따른다. 아래는 한 가정 기준이며, 서버는 여러 가정을 나눠 관리한다. 모듈 단위 구성은 [component_diagram.md](component_diagram.md)에 있다.

## 구성도

```mermaid
flowchart LR
    CAM["카메라 1대"]
    KID(["아이"])
    EDU(["교육자"])

    subgraph EDGE["Edge System (Edge_System, YOLOv5)"]
        direction TB
        DET["detect.py<br/>yolov5s.pt로 COCO 80종 검출<br/>검출 결과와 원본 프레임 전달"]
        CD["ChangeDetection<br/>사람이 떠나고 10초 뒤<br/>감시 영역 안 허용 목록을 종류별로 집계<br/>구성이 바뀔 때만 게시"]
        DET --> CD
    end

    subgraph SERVER["Service System (Service_System, Django + DRF)"]
        direction TB
        AUTH["토큰 인증<br/>역할 검사 · 가정 범위"]
        API["REST API<br/>게시 · 목록 · 알림 · 미션 생성<br/>완료 · 취소 · 요약"]
        JUDGE["완료 판정<br/>yolov5s.onnx + NMS<br/>사진 한 장의 종류별 개수"]
        DB[("SQLite<br/>Post: status · targets<br/>스탬프 · 완료 기록")]
        MEDIA[("사진 저장소<br/>media/")]
        WEB["서버 관리 화면 (운영자)<br/>관리자 페이지"]
        AUTH --> API
        API --> JUDGE
        API --> DB
        API --> MEDIA
        WEB --> DB
    end

    subgraph APP["Client System (Client_System, Android)"]
        direction TB
        LOGIN["로그인 · 로그아웃"]
        BOARD["미션 보드<br/>요약 배너 · 할 일 / 완료 탭<br/>제목 검색"]
        ALERT["알림 카드 (교육자)<br/>앱을 닫아도 30초마다 조회 · 푸시 알림<br/>미션 생성"]
        DETAIL["미션 상세<br/>정리 완료 인증 (아이)<br/>미션 취소 (교육자)"]
        CAMERA["인증 카메라<br/>후면 · 셔터로 한 장"]
        LOGIN --> BOARD
        BOARD --> ALERT
        BOARD --> DETAIL
        DETAIL --> CAMERA
    end

    CAM -->|영상| DET
    CD -->|"A1 토큰 발급"| AUTH
    CD -->|"A2 감시 영역 사진 + targets 게시"| API

    LOGIN -->|"A1 토큰 발급"| AUTH
    BOARD -->|"A3 목록 · A9 요약"| API
    ALERT -->|"A6 알림 · A7 미션 생성"| API
    DETAIL -->|"A4 상세 · A10 미션 취소"| API
    CAMERA -->|"A8 사진 한 장 → 판정 결과"| API

    KID --> APP
    EDU --> APP
    OPS(["운영자"])
    OPS -->|브라우저| WEB
```

## 동작 순서

```mermaid
sequenceDiagram
    autonumber
    participant E as 엣지 (YOLOv5)
    participant S as 서버 (Service_System)
    participant T as 교육자 앱
    participant K as 아이 앱

    E->>S: A2 사람이 떠나고 10초 뒤 구성이 바뀌어 있으면 감시 영역 사진 + targets 게시
    Note over S: 그 가정의 감지 기록 한 건을 덮어쓴다

    loop 앱을 닫아도 30초마다
        T->>S: A6 알림 조회
        S-->>T: 합계 3개 이상이고 진행 중인 미션이 없으면 알림 1건
    end

    T->>S: A7 미션 생성
    Note over S: 감지 기록이 미션(todo)이 된다

    K->>S: A3 할 일 목록 · A4 미션 상세
    K->>S: A8 셔터로 찍은 사진 한 장
    S-->>K: 종류별 검출 개수 / 목표 개수

    alt 정리 대상이 전부 찍힘
        Note over S: 미션 완료(done), 완료자와 시각 기록
        K->>S: A9 요약
        S-->>K: 스탬프 +1
    else 부족함
        Note over K: "책 2/2, 컵 0/1" 표시 후 다시 찍기
    end

    opt 교육자가 미션을 거둘 때
        T->>S: A10 미션 취소
    end
```

## 게시물 상태

```mermaid
stateDiagram-v2
    [*] --> detected: 엣지 게시 (A2)
    detected --> detected: 엣지 게시로 덮어쓰기 (A2)
    detected --> todo: 교육자가 미션 생성 (A7)
    todo --> done: 사진 한 장에 정리 대상이 전부 찍힘 (A8)
    todo --> detected: 교육자가 미션 취소 (A10)
    done --> [*]
```

미션 취소(A10) 때 감지 기록이 이미 있으면 취소한 미션은 `detected`로 돌아가지 않고 지워진다.
