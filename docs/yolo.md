# Edge_System (엣지 파트) 현재 구성

정리정돈 습관 게임의 엣지 카메라다. 요구조건 E-1 ~ E-8을 구현한 코드(`main`의 1차 반영 시점)를 설명한다. 설계 근거는 [Edge_System/DESIGN.md](../Edge_System/DESIGN.md)에 있다.

## 1. 역할

- 카메라 한 대의 영상에서 YOLOv5로 물건을 검출한다.
- 사람이 화면을 떠나고 대기 시간(기본 10초)이 지난 뒤, 감시 영역 안에 있는 허용 목록 물건의 종류별 개수를 센다.
- 그 구성이 직전에 올린 구성과 다르면, 감시 영역만큼 잘라낸 사진과 개수를 서버에 올린다(A2). 늘어도 줄어도 올린다.
- 알림 기준(합계 3개)은 엣지가 보지 않는다. 서버가 `targets`로 판단한다.

## 2. 기술 스택

- Ultralytics YOLOv5 추론 파이프라인([detect.py](../Edge_System/yolov5/detect.py)), 가중치 `yolov5s.pt`(git 추적 안 함), 클래스 정의 `data/coco128.yaml`(COCO 80종)
- 추론 기준값은 원본 기본값 그대로: 입력 640×640, 신뢰도 0.25, NMS IoU 0.45. 서버의 완료 판정도 같은 기준값을 쓴다.
- 연동 모듈([changedetection.py](../Edge_System/yolov5/changedetection.py)): `json`, `pathlib`, `time`, `cv2`, `requests`
- 가상환경: `Edge_System/yolov5/venv` (git 추적 안 함)

## 3. 파일 구성

```text
Edge_System/
├── DESIGN.md
└── yolov5/                       Ultralytics 원본 (아래 네 파일만 이 프로젝트에서 바꿈)
    ├── detect.py                 추론 루프. ChangeDetection 연동 다섯 곳
    ├── changedetection.py        변화 감지와 서버 게시 (새로 씀)
    ├── edge_config.example.json  설정 견본 (계정은 빈 값)
    ├── edge_config.json          실제 설정 (사용자가 만듦, git 제외)
    └── .gitignore                edge_config.json 제외, 견본은 포함하는 두 줄 추가
```

## 4. `detect.py` 연동 지점

| 지점 | 내용 |
| :--- | :--- |
| import | `from changedetection import ChangeDetection` |
| 저장 끄기 | `save_img = False`. 실행 인자와 상관없이 사진·영상을 저장하지 않는다(E-8) |
| 초기화 | 모델 로드 뒤 `cd = ChangeDetection(names)` |
| 프레임마다 호출 | `cd.add(names, det, 원본 프레임)`. `det`는 NMS를 거친 검출 결과(`x1, y1, x2, y2, 신뢰도, 클래스`), 원본 프레임은 박스가 그려지지 않은 `im0s` |
| 미리보기 | 화면 표시 직전에 `cd.draw_roi(im0)`. 미리보기 창에만 감시 영역 사각형을 그린다 |

- 허용 목록은 `--classes` 옵션으로 거르지 않는다. `person`까지 사라져 사람 판단을 할 수 없기 때문이다. 검출은 80종 전부 하고, 무엇을 셀지는 `ChangeDetection`이 정한다.

## 5. `ChangeDetection` 동작

### 5.1 시작 (`__init__`)
- 같은 폴더의 `edge_config.json`을 읽는다: 서버 주소, 엣지 계정, 허용 목록, 감시 영역, 대기 시간.
- A1(`POST /api-token-auth/`)로 토큰을 받아 `Authorization: Token <key>` 헤더를 만든다.
- 시작한 시각을 "사람이 마지막으로 보인 시각"으로 둔다. 그래서 시작 후 대기 시간이 지나면 한 번은 무조건 게시한다(물건이 없으면 `empty`).

### 5.2 프레임마다 (`add`)
1. **사람 보류 (E-7)**: 화면 어디든 `person`이 있으면 그 시각을 기록하고 끝낸다. 사람이 사라져도 대기 시간(`leave_delay_sec`)이 지날 때까지는 아무것도 하지 않는다. 대기 중 사람이 다시 보이면 처음부터 다시 잰다.
2. **세기 (E-2, E-6)**: 허용 목록에 있고 박스 중심이 감시 영역 안인 물건만 종류별로 센다.
3. **비교 (E-3)**: 직전에 올린 구성과 dict 전체를 비교해 다를 때만 게시한다.

### 5.3 게시 (`send`, A2)
| 항목 | 값 |
| :--- | :--- |
| `title` | 종류명 알파벳순 `"book 2, cup 1"`, 비어 있으면 `empty` |
| `text` | `"감지: <title>"` |
| `targets` | 알파벳순 JSON 문자열, 예: `{"book": 2, "cup": 1}` |
| `image` | 박스 없는 원본을 감시 영역만큼 잘라, 가로 640px 넘으면 줄인 JPEG. 메모리에서 만들어 디스크에 쓰지 않는다(E-8) |

- `author`, 날짜 필드는 보내지 않는다. 서버가 토큰 사용자와 받은 시각으로 채운다.
- 응답 200(덮어씀)과 201(새로 만듦)을 모두 성공으로 보고, `[edge] book 2, cup 1 -> 200` 한 줄을 출력한다.

## 6. 설정 (`edge_config.json`)

| 키 | 내용 | 견본 값 |
| :--- | :--- | :--- |
| `host` | 서버 주소 (끝에 `/` 없음) | `http://127.0.0.1:8000` |
| `username`, `password` | 그 가정의 엣지 계정 | 빈 값 |
| `allowed_classes` | 셀 종류 (계약의 기본 12종) | backpack, book, bottle, bowl, cell phone, cup, remote, scissors, sports ball, spoon, teddy bear, toothbrush |
| `roi` | 감시 영역 `[왼쪽, 위, 오른쪽, 아래]`, 화면 비율 0 ~ 1 | `[0.0, 0.0, 1.0, 1.0]` (화면 전체) |
| `leave_delay_sec` | 사람이 떠난 뒤 기다리는 시간(초) | `10` |

- 설치할 때 책장·정리함이 빠지도록 `roi`를 줄인다. 미리보기 창의 초록 사각형으로 확인한다.

## 7. 실행

```powershell
venv\Scripts\activate
copy edge_config.example.json edge_config.json
python detect.py --source 0
```

- `Edge_System/yolov5/`에서 실행한다. `edge_config.json`에 서버 주소와 엣지 계정을 채운다.
- 웹캠 한 대(`--source 0`)를 전제한다. `--nosave`는 붙이지 않아도 된다.
