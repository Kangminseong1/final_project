# YOLOv5 (엣지 파트) 기능 및 구성 정리

## 1. 역할 및 개요

`YOLOv5` 파트는 **카메라·비디오·이미지 스트림으로부터 실시간 객체 검출(Object Detection)을 수행하고, 이전 프레임 대비 새로운 객체가 등장했을 때만 이미지를 캡처해 서버(`PhotoBlogServer`)로 자동 전송하는 엣지(Edge) 디바이스 역할**을 담당합니다.

- Ultralytics YOLOv5 표준 추론 파이프라인(`detect.py`)에 커스텀 변화 감지 모듈(`changedetection.py`의 `ChangeDetection` 클래스)을 통합한 구조
- 매 프레임의 검출 결과를 무조건 업로드하지 않고, **객체 클래스의 출현 상태가 `0 -> 1`로 변한 시점(변화 감지)**에만 이미지를 축소 저장·업로드하여 불필요한 중복 전송과 네트워크 부하를 줄이는 엣지 필터링 수행

---

## 2. 기술 스택 및 환경

- **객체 검출 프레임워크**: Ultralytics YOLOv5 (PyTorch 기반 추론, `DetectMultiBackend`) ([detect.py](../YOLOv5/yolov5/detect.py))
- **기본 모델 및 데이터셋 설정**:
  - 기본 가중치: `YOLOv5/yolov5/yolov5s.pt`
  - 기본 클래스 정의: `data/coco128.yaml` (COCO 80개 클래스: `person`, `bicycle`, `car`, ..., `toothbrush`) ([coco128.yaml](../YOLOv5/yolov5/data/coco128.yaml))
  - 기본 추론 파라미터: 입력 크기 `imgsz=(640, 640)`, 신뢰도 임계값 `conf_thres=0.25`, NMS IoU 임계값 `iou_thres=0.45`, 최대 검출 수 `max_det=1000`
- **커스텀 엣지 연동 모듈 의존성** ([changedetection.py](../YOLOv5/yolov5/changedetection.py)):
  - `cv2` (OpenCV): 캡처 프레임 `320x240` 리사이징 및 JPEG 파일 저장
  - `requests`: 토큰 발급 및 REST API 멀티파트 업로드
  - `pathlib`, `os`, `datetime`: 날짜·시간 기반 로컬 저장 경로 생성 및 ISO 타임스탬프 생성

---

## 3. 디렉터리 및 핵심 파일 구성

```text
YOLOv5/
└── yolov5/
    ├── detect.py               # YOLOv5 추론 루프 및 ChangeDetection 연동 메인 스크립트
    ├── changedetection.py      # 변화 감지(ChangeDetection), 로컬 저장 및 서버 업로드 모듈
    ├── yolov5s.pt              # 사전 학습된 YOLOv5s PyTorch 가중치 파일
    ├── data/                   # coco128.yaml 등 데이터셋 설정 및 샘플 미디어
    ├── models/                 # YOLOv5 네트워크 아키텍처 및 DetectMultiBackend 정의
    ├── utils/                  # 데이터로더(LoadImages, LoadStreams 등), NMS, 시각화 유틸리티
    ├── classify/               # YOLOv5 분류 스크립트
    ├── segment/                # YOLOv5 세그멘테이션 스크립트
    └── runs/detect/            # 추론 결과 및 detected/ 캡처 이미지 저장 경로
```

---

## 4. 핵심 모듈 및 동작 흐름

### 4.1 `detect.py` 내 커스텀 연동 지점 ([detect.py](../YOLOv5/yolov5/detect.py))

표준 YOLOv5 `detect.py`의 `run()` 함수에 다음 4가지 커스텀 로직이 추가되어 있습니다:

1. **모듈 임포트** ([detect.py#L49](../YOLOv5/yolov5/detect.py#L49)): `from changedetection import ChangeDetection`
2. **변화 감지기 초기화** ([detect.py#L203](../YOLOv5/yolov5/detect.py#L203)): 모델 로드 후 워밍업 직전에 `cd = ChangeDetection(names)` 호출
3. **프레임별 검출 벡터 기록** ([detect.py#L250-L262](../YOLOv5/yolov5/detect.py#L250-L262)):
   - 이미지/프레임마다 클래스 수(`len(names)`) 길이의 `detected` 배열을 `0`으로 초기화
   - NMS 이후 검출된 모든 객체의 클래스 인덱스 `cls`에 대해 `detected[int(cls)] = 1` 설정 (해당 프레임에서 클래스별 존재 여부를 0/1 이진 벡터로 표현)
4. **변화 감지 호출** ([detect.py#L289](../YOLOv5/yolov5/detect.py#L289)):
   - 바운딩 박스를 최종 이미지에 반영(`annotator.result()`)하기 전, 원본 복사본 `im0`과 함께 `cd.add(names, detected, save_dir, im0)` 호출

### 4.2 `ChangeDetection` 클래스 상세 ([changedetection.py](../YOLOv5/yolov5/changedetection.py))

#### (1) 서버 접속 설정 및 토큰 발급 (`__init__`)

- **대상 서버(`HOST`)**: `'https://alstjde241.pythonanywhere.com'` (로컬 테스트용 `'http://127.0.0.1:8000'` 주석 포함)
- **계정 정보**: `username = 'kmsbob'`, `password = '1111'`
- 초기화 시 클래스 개수만큼 `self.result_prev`를 `0`으로 채우고, `POST <HOST>/api-token-auth/` 요청으로 인증 토큰(`res.json()['token']`)을 발급받아 `self.token`에 저장합니다. (`res.raise_for_status()`로 실패 시 즉시 예외 발생)

#### (2) 프레임 간 변화 감지 로직 (`add`)

- `author = 1`, `title = ''`, `text = ''`, `change_flag = 0`으로 초기화한 뒤 모든 클래스 인덱스 `i`를 순회합니다.
- **검출 조건**: `self.result_prev[i] == 0 and detected_current[i] == 1`
  - 이전 프레임에는 없던 클래스 `names[i]`가 현재 프레임에 새로 나타났을 때만 `change_flag = 1`로 설정합니다.
  - `self.title`에는 조건을 만족한 마지막 신규 클래스명을 대입하고, `self.text`에는 새로 감지된 모든 클래스명을 `", "`로 이어 붙여 누적합니다.
- 비교가 끝나면 `self.result_prev = detected_current[:]`로 현재 상태를 저장해 다음 프레임과 비교합니다.
- **결과**: `change_flag == 1`인 경우에만 `self.send(save_dir, image)`를 실행하여, 동일 객체가 화면에 계속 유지되는 동안에는 서버에 중복 게시물을 생성하지 않습니다.

#### (3) 이미지 로컬 저장 및 서버 업로드 (`send`)

1. **로컬 캡처 저장**:
   - 경로: `<cwd>/<save_dir>/detected/<년>/<월>/<일>/<시>-<분>-<초>-<마이크로초>.jpg`
   - OpenCV `cv2.resize(image, dsize=(320, 240), interpolation=cv2.INTER_AREA)`로 이미지를 `320x240` 해상도로 축소한 뒤 디스크에 기록
2. **서버 REST API 업로드**:
   - 요청 대상: `POST <HOST>/api_root/Post/`
   - 헤더: `{'Authorization': 'JWT ' + self.token, 'Accept': 'application/json'}`
   - 폼 데이터(`data`): `author` (`1`), `title`, `text`, `created_date` (`now.isoformat()`), `published_date` (`now.isoformat()`)
   - 파일(`files`): 저장한 `320x240` JPEG 이미지(`'image'`)
   - 서버(`IntruderImage.perform_create`)가 이 이미지를 수신하면, 서버 측 `yolov5s.onnx` 모델로 한 번 더 객체를 분석해 `Post.label` 필드에 저장합니다.
