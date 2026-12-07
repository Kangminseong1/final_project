# 엣지 세부 설계 (`Edge_System`)

정리정돈 습관 게임의 엣지 파트를 어떻게 만들지 정한 문서다. 무엇을 만들지는 루트 [CLAUDE.md](../CLAUDE.md)의 고정된 결정·인터페이스 계약과 [idea4_requirements.md](../docs/idea4_requirements.md) 3.3절(어질러짐 기준)·3.4절(E-1 ~ E-8)을 따른다. 이 문서는 그 안에서 구현 방식만 정한다.

## 0. 요약

- 엣지 카메라는 한 대다(고정된 결정 9). 엣지 프로세스 하나가 그 카메라 하나를 맡고, 구역 구분은 두지 않는다.
- `detect.py`는 프레임마다 **NMS를 거친 검출 결과(`det`)와 박스 없는 원본 프레임**을 `ChangeDetection`에 넘기기만 한다. 세고 거르고 판단하는 일은 모두 `ChangeDetection`이 한다.
- `ChangeDetection`은 프레임마다 아래 순서로 처리한다.
  1. 화면 어디든 `person`이 하나라도 있으면 **그 프레임은 아무것도 하지 않는다**. 사람이 사라진 뒤에도 **설정한 대기 시간(기본 10초)이 지날 때까지** 아무것도 하지 않는다(E-7).
  2. 사람이 없으면, 허용 목록에 있고 **박스 중심이 감시 영역 안**인 물건만 종류별로 센다(E-2, E-6).
  3. 그 구성이 **직전에 올린 구성과 다르면** 게시한다. 늘어도 줄어도 올린다(E-3).
- 게시는 A2 하나다. `title`, `text`, `image`, `targets`만 보내고 `Authorization: Token <key>` 헤더를 붙인다. 토큰은 시작할 때 A1로 한 번 받는다(E-4, E-5).
- 사진은 박스 없는 원본을 **감시 영역만큼 잘라낸 뒤** 크기를 줄여 메모리에서 JPEG로 만들어 보낸다. 엣지 PC에는 사진도 영상도 남기지 않는다(E-8).
- 알림 기준(합계 3개)은 엣지에 넣지 않는다.
- 서버 주소·계정·허용 목록·감시 영역은 소스에서 빼서 `yolov5/edge_config.json`에 둔다.

### 요구조건 대응표

| ID | 요구조건 | 다루는 곳 |
| :--- | :--- | :--- |
| E-1 | `yolov5s.pt`로 카메라 스트림에서 COCO 80종 검출 | 1.1절 (기존 추론 파이프라인 유지), 4.4절 실행 방법 |
| E-2 | 허용 목록 밖의 종류(`person` 포함)는 개수에서 제외 | 2.2절 (허용 목록 필터), 4.1절 `allowed_classes` |
| E-3 | 종류별 개수를 이전 상태와 비교, 구성이 바뀐 때에만 게시 | 2.2절 (개수 집계), 2.3절 (변화 감지) |
| E-4 | 사진과 `targets` 전체를 담고 제목은 `book 2, cup 1` 형식 | 2.4절 (제목·본문 규칙), 3.2절 (A2 요청 구성), 3.3절 (사진) |
| E-5 | 토큰을 발급받아 `Token <key>` 헤더로 게시 | 3.1절 (A1), 3.2절 (헤더) |
| E-6 | 감시 영역(사각형 하나) 안에 박스 중심이 있는 물건만 셈 | 2.2절 (중심 판정), 4.2절 `roi` 설정과 정하는 법 |
| E-7 | 사람이 보이는 동안 게시하지 않고, 떠난 뒤 구성이 다를 때만 게시 | 2.1절 (사람 보류와 떠난 뒤 대기 시간), 2.3절 (대기 후 비교, 시작 직후 동작), 4.1절 `leave_delay_sec` |
| E-8 | 박스 없는 원본을 감시 영역만큼 잘라 올리고, 엣지 PC에 저장하지 않음 | 1.3절 (원본 전달, 저장 끄기), 3.3절 (자르기·축소·메모리 인코딩) |

---

## 1. 검출 결과 넘기기 (`detect.py` 변경)

### 1.1 그대로 두는 것 (E-1)

- 모델 `yolov5s.pt`, 클래스 정의 `data/coco128.yaml`(COCO 80종), 추론 크기·신뢰도·NMS 기준값은 원본 기본값을 그대로 쓴다. 서버의 완료 판정도 같은 모델과 같은 기준값(신뢰도 0.25, IoU 0.45)을 쓴다.
- 허용 목록은 NMS의 `--classes` 옵션으로 구현하지 않는다. `--classes`로 거르면 `person`까지 사라져 사람 보류(E-7)를 할 수 없다. 검출은 80종 전부 하고, 무엇을 셀지는 `ChangeDetection`이 정한다.

### 1.2 `detect.py`가 넘기는 것

`detect.py`는 개수를 세지 않는다. 프레임마다 아래 두 가지를 그대로 넘긴다.

| 넘기는 것 | 내용 |
| :--- | :--- |
| `det` | NMS를 거친 그 프레임의 검출 결과. `N × 6` 텐서로, 한 줄이 `x1, y1, x2, y2, 신뢰도, 클래스 번호`다. `if len(det):` 블록 첫 줄의 `scale_boxes`로 좌표가 이미 **원본 프레임의 픽셀 좌표**로 바뀌어 있다. 검출이 없으면 빈 텐서다 |
| 원본 프레임 | 박스가 그려지지 않은 원본. `im0s[i]`(웹캠) 또는 `im0s`(그 밖) |

- 감시 영역 판정과 사람 판정을 `ChangeDetection`에 모은 이유: 셋 다 같은 `det`와 같은 설정(감시 영역, 허용 목록)을 쓰고, 원본 파일인 `detect.py`의 변경을 줄일 수 있다.
- 지금 넘기는 `im0`은 `Annotator`가 박스를 제자리에 그린 배열이다. 웹캠은 화면 표시가 기본으로 켜져 있어(`check_imshow`) 박스가 늘 그려진다. `im0`은 `im0s`에서 `.copy()`로 만든 것이므로 `im0s`는 손대지 않은 원본이다. 추가 복사가 필요 없다.
- NMS를 거친 박스만 세므로 같은 물건이 두 번 세어지지 않는다고 본다(고정된 결정 8).

### 1.3 바꾸는 곳

| 지점 | 지금 | 바꾼 뒤 |
| :--- | :--- | :--- |
| 저장 여부 (`run()` 안, `save_img = not nosave and ...`) | 웹캠이면 참. 스트림 전체를 `runs/detect/expN/*.mp4`로 녹화한다 | `save_img = False`. 실행 인자와 상관없이 사진·영상을 저장하지 않는다(E-8) |
| 프레임별 배열 초기화 (`annotator` 생성 직후) | `detected = [0 for i in range(len(names))]` | 지운다 |
| 박스마다 기록 (`for *xyxy, conf, cls in reversed(det):` 첫 줄) | `detected[int(cls)] = 1` | 지운다 |
| 호출 (`annotator.result()` 직전, `if len(det):` 블록 밖) | `cd.add(names, detected, save_dir, im0)` | `cd.add(names, det, im0s[i] if webcam else im0s)` |
| 화면 표시 (`if view_img:` 안, `cv2.imshow` 직전) | 없음 | `cd.draw_roi(im0)`. 표시 화면에만 감시 영역 사각형을 그린다(4.2절). 저장되지 않는다 |

- **저장은 `save_img` 한 줄에서 끈다.** 웹캠 기본 실행이 방 영상을 통째로 녹화하므로, `--nosave`를 빠뜨려도 E-8이 지켜지게 코드에서 막는다. `--save-txt`, `--save-crop`, `--save-csv`는 기본이 꺼져 있고 쓰지 않는다(특히 `--save-crop`은 물건 사진을 남긴다). 실행할 때마다 빈 `runs/detect/expN` 폴더는 생기지만 그 안에 파일은 없다.
- **호출 위치는 그대로 `if len(det):` 블록 밖이다.** 물건도 사람도 없는 프레임도 빈 `det`로 전달되어 "물건이 치워진" 변화가 감지된다.
- `import` 지점과 초기화 지점(`cd = ChangeDetection(names)`)은 바꾸지 않는다. 실행 인자도 추가하지 않는다. 설정은 `ChangeDetection`이 고정 경로에서 읽는다(4.1절).

---

## 2. 변화 감지 (`ChangeDetection` 변경)

`add(names, det, image)`는 프레임마다 불리고, 아래 2.1 → 2.2 → 2.3 순서로 처리한다.

### 2.1 사람 보류와 떠난 뒤 대기 (E-7)

```python
labels = [(names[int(c)], (x1 + x2) / 2, (y1 + y2) / 2)
          for x1, y1, x2, y2, _, c in det.tolist()]
now = time.monotonic()
if any(name == "person" for name, _, _ in labels):
    self.last_person = now                 # 사람이 보일 때마다 시각을 갱신
    return
if now - self.last_person < self.leave_delay:
    return                                 # 떠난 지 아직 대기 시간이 안 됨
```

- **사람이 있다** = 그 프레임의 `det`에 `person`이 하나라도 있다. 위치·크기·감시 영역 안팎을 보지 않는다. 감시 영역 밖에 있어도 화면에 있으면 보류한다.
- 신뢰도 기준은 다른 종류와 같다(NMS의 0.25를 넘은 박스).
- **떠난 뒤 대기 시간**: 사람이 마지막으로 보인 시각(`self.last_person`)에서 `leave_delay_sec`(기본 10초, 4.1절)가 지나기 전까지는 사람이 없어도 보류한다. 대기 중에 사람이 다시 보이면 그 시각부터 다시 센다. 즉 **사람이 없는 상태가 대기 시간 동안 이어져야** 게시를 시작한다(E-7).
  - 이 대기 시간이 있으면, 사람이 화면 가장자리에서 잠깐 안 잡히거나 나갔다 곧 돌아오는 동안의 어중간한 구성이 올라가지 않는다. 몸 일부가 걸친 사진이 올라갈 가능성도 줄어든다.
  - 시각은 `time.monotonic()`으로 잰다. PC 시계를 바꿔도 대기 시간이 틀어지지 않는다.
- 보류하는 프레임(사람이 있거나 대기 중)에서는 **비교도 하지 않고 `self.prev`도 바꾸지 않는다.** 그래서 사람이 머무는 동안 물건을 놓았다 치웠다 해도 아무것도 올라가지 않는다. "놀고 있는 동안 쓰는 물건은 세지 않는다"(3.3절 어질러짐 기준)가 이것이다.
- 대기 시간이 지난 뒤의 프레임은 2.2 → 2.3으로 진행해 직전에 올린 구성과 비교한다. 다를 때만 올리고, 이후 사람이 다시 나타나기 전까지는 구성이 바뀔 때마다 바로 올린다.
- 대기 시간 말고 연속 프레임 확인 같은 다른 오검출 대책은 두지 않는다(고정된 결정 8). 그래도 사람이 찍힌 사진이 올라갈 수 있다는 점은 요구조건 3.7절 전제로 두고 현장 테스트 T5에서 확인한다.

### 2.2 감시 영역 안의 허용 목록 물건 세기 (E-2, E-6)

```python
x1, y1, x2, y2 = self.roi_px(image)          # 4.2절, 원본 픽셀 좌표
current = {}
for name, cx, cy in labels:
    if name in self.allowed_classes and x1 <= cx < x2 and y1 <= cy < y2:
        current[name] = current.get(name, 0) + 1
```

- **박스 중심 판정**: 박스 중심 `((x1+x2)/2, (y1+y2)/2)`가 감시 영역 사각형 안이면 센다. 왼쪽·위 경계는 포함하고 오른쪽·아래 경계는 뺀다. 박스가 감시 영역에 걸쳐 있어도 중심이 밖이면 세지 않는다.
- `det`의 좌표와 감시 영역 모두 원본 프레임의 픽셀 좌표라 그대로 비교한다.
- 허용 목록(`allowed_classes`, `set`)에 없는 종류는 몇 개가 보이든 버린다. `person`은 목록에 없으므로 개수에 들어가지 않는다(2.1절에서 사람 판단에만 쓴다).
- 개수가 1 이상인 종류만 담는다. 아무것도 없으면 `{}`다. 계약의 `targets` 형태와 같다.

### 2.3 이전 구성과 비교 (E-3, E-7)

```python
if current == self.prev:
    return
self.prev = current
self.send(current, image)
```

- **`self.prev`는 직전에 게시한 `targets`다.** 사람이 있던 프레임과 대기 중인 프레임은 2.1에서 빠지므로, 비교 대상은 언제나 "마지막으로 올린 구성"이다.
- **비교는 dict 전체의 동등 비교다.** 종류가 나타나거나 사라질 때, 같은 종류의 개수가 늘거나 줄 때 모두 다르다고 판정된다.
- **시작 직후**: `self.prev`의 처음 값은 `None`이고, `self.last_person`의 처음 값은 **시작한 시각**이다. 엣지를 켠 사람이 방금 떠났다고 보는 것이다. 따라서 시작 후 대기 시간 동안 사람이 보이지 않으면 그때 한 번 무조건 게시된다(물건이 없어도 `{}`로). 시작할 때 사람이 화면에 있으면 그 사람이 떠나고 대기 시간이 지난 뒤에 올린다. 엣지를 꺼 두었던 동안의 오래된 구성이 서버의 `detected` Post로 남지 않게 하기 위해서다(고정된 결정 3, 현장 테스트 T1).
- 같은 구성이 계속 보이는 동안에는 게시하지 않는다.
- 연속 프레임 확인, 깜빡임 억제, 최소 게시 간격은 두지 않는다(고정된 결정 8).
- 지금 코드의 `result_prev`, `author`, `title`, `text` 클래스 속성과 `change_flag`는 없앤다.

### 2.4 제목과 본문 (E-4)

| 필드 | 규칙 | 예 |
| :--- | :--- | :--- |
| `title` | `targets`를 종류명 알파벳순으로 `"<종류명> <개수>"`를 만들어 `", "`로 잇는다. 개수가 1이어도 적는다. 비어 있으면 `empty` | `book 2, cup 1` · `empty` |
| `text` | `"감지: <title>"` | `감지: book 2, cup 1` · `감지: empty` |

- 종류명 알파벳순으로 정렬하는 이유: 같은 구성이면 언제 감지되든 제목이 한 글자도 다르지 않게 하기 위해서다. 검출 순서는 프레임마다 달라질 수 있다. `targets` JSON도 같은 순서로 보낸다(3.2절).
- 설정의 `tag`(4.1절)가 있으면 `title` 앞에 `[tag] `를 붙인다. 예: `[ID] book 2, cup 1`. 같은 게시물을 엣지·서버·앱 화면에서 알아보기 위한 식별 문자열이다. `text`와 `targets`에는 붙이지 않는다.
- `text`는 계약상 비어 있지 않은 감지 설명이다. 엣지가 한 번 쓰면 이후 아무도 고치지 않는다.
- 알림 기준(합계 3개 이상)은 제목·본문 어디에도 반영하지 않는다. 서버가 `targets`로 판단한다.

---

## 3. 서버 전송 (A1, A2)

### 3.1 토큰 발급 — A1 (E-5)

- `__init__`에서 한 번 부른다: `POST {host}/api-token-auth/`, 폼 `username`, `password` → 응답의 `token`.
- 받은 토큰으로 헤더를 만들어 들고 있는다: `{"Authorization": f"Token {token}", "Accept": "application/json"}`. 지금의 `JWT ` 접두어는 `Token `으로 바꾼다.
- 토큰을 콘솔에 출력하지 않는다(지금의 `print(self.token)` 삭제).
- 토큰 만료·재발급은 다루지 않는다.

### 3.2 게시 — A2 (E-4, E-5)

`POST {host}/api_root/Post/`, multipart.

| 부분 | 이름 | 값 |
| :--- | :--- | :--- |
| 헤더 | `Authorization` | `Token <key>` (3.1절) |
| 폼 | `title` | 2.4절 규칙 |
| 폼 | `text` | 2.4절 규칙 |
| 폼 | `targets` | `json.dumps(targets_sorted, ensure_ascii=False)`. 종류명 알파벳순 dict. 예: `{"book": 2, "cup": 1}`, 빈 구성은 `{}` |
| 파일 | `image` | 3.3절의 JPEG 바이트. 파일 이름은 `detected.jpg`, 형식은 `image/jpeg` |

- **보내지 않는 필드**: `author`, `created_date`, `published_date`. 계약상 서버가 토큰의 사용자와 받은 시각으로 채운다. `status`, `reward_points` 등도 서버 몫이므로 보내지 않는다.
- 응답 코드는 200이든 201이든 성공으로 본다. 서버는 `detected` Post가 이미 있으면 그 한 건을 덮어쓰고 200을, 없으면 새로 만들고 201을 돌려준다(계약의 게시 규칙).
- 응답은 두 줄로 출력한다. 첫 줄은 시각과 `changedetection.py`의 경로, 둘째 줄은 서버 주소, 게시물 번호, 제목, 상태 코드, 서버의 게시 시각이다. 예: `[edge] http://127.0.0.1:8000  post #5  "book 2, cup 1" -> 200  published 2026-11-16T10:20:00`. 현장 테스트 1단계에서 엣지가 센 개수를 이 줄로 기록한다.
- 실패 시 재시도·큐잉은 하지 않는다. 게시는 추론 루프 안에서 동기로 부른다(구성이 바뀔 때만 부르므로 빈도가 낮다).

### 3.3 사진 (E-8)

순서는 **자르기 → 줄이기 → 메모리에서 JPEG 만들기**다.

1. **자르기**: 박스 없는 원본 프레임을 감시 영역의 픽셀 좌표로 자른다. `crop = image[y1:y2, x1:x2]`. 2.2절에서 쓴 것과 같은 좌표다.
2. **줄이기**: 자른 사진의 가로가 640px보다 크면 가로 640px로 줄이고 세로는 비율을 유지한다. 640px 이하면 그대로 둔다. 보간은 `cv2.INTER_AREA`.
3. **JPEG 만들기**: `cv2.imencode(".jpg", crop)`으로 메모리에서 바이트를 만들어 그대로 A2에 싣는다. **디스크에 쓰지 않는다.**

- 자르기를 먼저 하는 이유: 줄인 뒤에 자르면 감시 영역 부분의 해상도가 그만큼 낮아진다. 원본에서 먼저 잘라야 감시 영역 안의 작은 물건을 교육자가 알아보기 쉽다.
- 640px 기준: 지금의 320×240 고정은 컵·리모컨 같은 작은 물건을 알아보기 어렵고, 화면비를 찌그러뜨린다. 일반 웹캠(640×480)은 감시 영역을 잘라내면 640px 이하가 되므로 대개 원본 해상도 그대로 올라간다.
- 지금의 로컬 기록(`<save_dir>/detected/...`에 저장한 뒤 다시 열어 올리기)은 없앤다. `send`는 `save_dir`를 받지 않는다. `detect.py`의 영상 저장도 끈다(1.3절). 그래서 엣지 PC에는 사진도 영상도 남지 않는다(현장 테스트 T5).
- 사진에 사람이 찍히지 않는 것은 2.1절의 사람 보류에 기댄다. 사람이 있는 프레임에서는 게시하지 않으므로 사진도 만들지 않는다.

---

## 4. 설정 항목

### 4.1 설정 파일 `yolov5/edge_config.json`

형식은 JSON(표준 라이브러리만으로 읽을 수 있다). 경로는 `changedetection.py`와 같은 폴더로 고정한다: `pathlib.Path(__file__).parent / "edge_config.json"`. 실행 위치와 상관없이 같은 파일을 읽는다. `ChangeDetection.__init__`이 `encoding="utf-8"`로 읽는다. 시작할 때 한 번만 읽으므로 고친 뒤에는 다시 실행한다.

| 키 | 타입 | 뜻 | 예 |
| :--- | :--- | :--- | :--- |
| `host` | 문자열 | 서버 주소. 끝에 `/`를 붙이지 않는다 | `http://127.0.0.1:8000` |
| `username` | 문자열 | 카메라가 속한 가정의 엣지(`edge` 역할) 계정 아이디. 운영자가 관리자 페이지에서 만든다 | (예시 파일에서는 빈 값) |
| `password` | 문자열 | 그 계정의 비밀번호 | (예시 파일에서는 빈 값) |
| `allowed_classes` | 문자열 배열 | 개수에 넣을 종류. COCO 영문 클래스명과 철자가 정확히 같아야 한다 | 아래 기본값 |
| `roi` | 숫자 4개 배열 | 감시 영역 `[왼쪽, 위, 오른쪽, 아래]`. 화면 너비·높이에 대한 비율(0 ~ 1) | `[0.0, 0.35, 1.0, 1.0]` |
| `leave_delay_sec` | 숫자 | 사람이 화면에서 사라진 뒤 게시를 시작하기까지 기다리는 시간(초). 기본 10 | `10` |
| `tag` | 문자열 | 제목 앞에 붙이는 식별 문자열(2.4절). 비우면 붙이지 않는다 | `""` |

`leave_delay_sec` 기본값 10초의 근거: 문을 나서거나 화면 가장자리를 지나는 동안 사람이 잠깐 안 잡히는 경우를 넘길 만큼 길고, 알림이 늦어졌다고 느끼지 않을 만큼 짧다. 교육자 앱은 30초마다 알림을 조회하므로, 사람이 떠난 뒤 알림까지는 최대 약 40초(대기 10초 + 조회 30초)가 걸린다. 현장 테스트에서 길거나 짧으면 이 값만 고친다.

`allowed_classes` 기본값(아이 방·거실에서 흩어지기 쉬운 물건). 이 12종은 계약의 "정리 대상이 되는 종류" 기본값이고 앱의 한글 표시명도 여기에 맞춰져 있으므로, 기본값을 바꾸려면 계약 변경 제안으로 올린다. 현장 테스트 1단계에서 빠지는 종류도 기획 세션이 계약을 고친 뒤 이 목록에서 뺀다:

```json
["backpack", "book", "bottle", "bowl", "cell phone", "cup", "remote",
 "scissors", "sports ball", "spoon", "teddy bear", "toothbrush"]
```

- `person`, 가구(`chair`, `couch`, `bed`, `dining table`), 가전(`tv`, `laptop` 등)은 넣지 않는다. 늘 그 자리에 있는 물건이 개수에 들어가면 알림이 꺼지지 않는다.
- 목록에 COCO에 없는 이름을 적으면 그 종류는 그냥 세지 않는다(검사하지 않는다).

### 4.2 감시 영역 `roi` (E-6)

- **형식은 화면 비율이다.** `[0.0, 0.35, 1.0, 1.0]`은 "가로 전체, 세로는 위에서 35% 지점부터 맨 아래까지"다. 픽셀 대신 비율로 두는 이유: 웹캠 해상도를 바꿔도(640×480 ↔ 1280×720) 설정을 고칠 필요가 없고, 사람이 화면을 보며 어림잡기 쉽다.
- **픽셀 좌표로 바꾸기**: `roi_px(image)`가 프레임의 높이 `h`·너비 `w`로 `int(왼쪽*w), int(위*h), int(오른쪽*w), int(아래*h)`를 돌려준다. 2.2절의 중심 판정과 3.3절의 자르기가 같은 값을 쓴다.
- **기본값은 화면 전체 `[0.0, 0.0, 1.0, 1.0]`이다.** 설치할 때 책장·정리함이 빠지도록 줄인다.
- 사각형은 하나만 둔다. 모양이 복잡한 영역이나 여러 영역은 두지 않는다.
- **정하는 법**(설치할 때 한 번, 카메라가 움직이면 다시):
  1. `edge_config.json`의 `roi`에 어림값을 적고 실행한다.
  2. 웹캠 실행에서는 미리보기 창이 기본으로 뜨고, 그 창에 감시 영역이 초록 사각형으로 그려진다(`draw_roi`, 1.3절). 박스도 함께 보인다.
  3. 사각형이 바닥만 감싸고 책장·정리함이 밖에 있는지 보고, 아니면 값을 고쳐 다시 실행한다.
  4. 마지막으로 관리자 페이지에서 감지 기록 사진이 같은 범위로 잘려 올라왔는지 본다(현장 테스트 T3, T5).
- `draw_roi`는 미리보기 창의 배열에만 그린다. 서버로 가는 사진은 원본(`im0s`)에서 자르므로 사각형이 찍히지 않는다.

### 4.3 설정 파일 두 개

- `yolov5/edge_config.example.json`: 위 키를 모두 담되 `username`·`password`는 빈 문자열, `roi`는 기본값 `[0.0, 0.0, 1.0, 1.0]`, `leave_delay_sec`는 `10`으로 둔 견본. 문서와 함께 읽히는 파일이므로 실제 계정을 적지 않는다.
- `yolov5/edge_config.json`: 사용자가 견본을 복사해 실제 값을 채운 파일. 계정이 들어가므로 공유·커밋하지 않는다.
- `yolov5/.gitignore`에 `edge_config.json`을 넣는다. 지금 이 파일의 `*.json` 규칙이 두 파일을 모두 무시하고 있으므로, 견본이 저장소에 남도록 `!edge_config.example.json`도 함께 넣는다. `.gitignore`는 Ultralytics 원본 파일이지만 기획 세션의 요청으로 이 두 줄만 덧붙인다.
- 지금 `changedetection.py`의 클래스 속성에 적힌 서버 주소와 계정은 소스에서 지운다.

### 4.4 실행

`yolov5/` 폴더에서:

```bash
python detect.py --source 0
```

- 소스 하나를 전제한다. `ChangeDetection`이 구성 하나만 기억하므로 `--source`에 여러 스트림을 묶어 넘기지 않는다.
- `--nosave`는 붙이지 않아도 된다. 저장은 코드에서 꺼져 있다(1.3절).

---

## 5. 변경할 파일 목록

| 파일 | 구분 | 변경 내용 |
| :--- | :--- | :--- |
| `yolov5/detect.py` | 수정 | 1.3절의 다섯 곳: `save_img = False`, `detected` 두 줄 삭제, `cd.add(names, det, 원본)` 호출, 미리보기 창의 `cd.draw_roi(im0)`. 그 밖은 그대로 |
| `yolov5/changedetection.py` | 수정 | 전면 재작성(5.1절). 하드코딩된 서버 주소·계정과 로컬 사진 저장 삭제 |
| `yolov5/edge_config.example.json` | 신규 | 4.3절 견본 (계정은 빈 값, `roi`는 화면 전체, `leave_delay_sec`는 10) |
| `yolov5/edge_config.json` | 신규 (사용자가 만듦) | 실제 값. 이 문서나 대화에 내용을 옮겨 적지 않는다 |
| `yolov5/.gitignore` | 수정 | 4.3절의 두 줄 추가: `edge_config.json`, `!edge_config.example.json` |

`yolov5/`의 나머지 Ultralytics 원본 파일은 건드리지 않는다. 새 의존성은 없다(`json`은 표준 라이브러리, `cv2`·`requests`는 이미 쓰고 있다).

- `yolov5/runs/`(옛 녹화 영상과 `detected/` 사진)와 `__pycache__/`는 초기 정리에서 삭제함.

### 5.1 `changedetection.py` 뼈대

```python
import json
import pathlib
import time
import cv2
import requests

class ChangeDetection:
    def __init__(self, names):
        config_path = pathlib.Path(__file__).parent / "edge_config.json"
        cfg = json.load(open(config_path, encoding="utf-8"))
        self.host = cfg["host"]
        self.allowed_classes = set(cfg["allowed_classes"])
        self.roi = cfg.get("roi", [0.0, 0.0, 1.0, 1.0])
        self.leave_delay = cfg.get("leave_delay_sec", 10)
        self.last_person = time.monotonic()        # 시작 = 사람이 방금 떠남
        self.prev = None
        res = requests.post(self.host + "/api-token-auth/",
                            {"username": cfg["username"], "password": cfg["password"]})
        self.headers = {"Authorization": "Token " + res.json()["token"],
                        "Accept": "application/json"}

    def roi_px(self, image):                       # 4.2절
        h, w = image.shape[:2]
        l, t, r, b = self.roi
        return int(l * w), int(t * h), int(r * w), int(b * h)

    def draw_roi(self, view):                      # 미리보기 창 전용
        x1, y1, x2, y2 = self.roi_px(view)
        cv2.rectangle(view, (x1, y1), (x2 - 1, y2 - 1), (0, 255, 0), 2)

    def add(self, names, det, image):
        labels = [(names[int(c)], (x1 + x2) / 2, (y1 + y2) / 2)
                  for x1, y1, x2, y2, _, c in det.tolist()]
        now = time.monotonic()
        if any(n == "person" for n, _, _ in labels):        # 2.1절 E-7
            self.last_person = now
            return
        if now - self.last_person < self.leave_delay:       # 떠난 뒤 대기
            return
        x1, y1, x2, y2 = self.roi_px(image)                 # 2.2절 E-2, E-6
        current = {}
        for n, cx, cy in labels:
            if n in self.allowed_classes and x1 <= cx < x2 and y1 <= cy < y2:
                current[n] = current.get(n, 0) + 1
        if current == self.prev:                            # 2.3절 E-3
            return
        self.prev = current
        self.send(current, image[y1:y2, x1:x2])

    def send(self, targets, crop):
        targets = dict(sorted(targets.items()))
        title = ", ".join(f"{k} {v}" for k, v in targets.items()) or "empty"
        text = f"감지: {title}"
        h, w = crop.shape[:2]                               # 3.3절 E-8
        if w > 640:
            crop = cv2.resize(crop, (640, round(h * 640 / w)), interpolation=cv2.INTER_AREA)
        jpg = cv2.imencode(".jpg", crop)[1].tobytes()
        res = requests.post(self.host + "/api_root/Post/",
                            data={"title": title, "text": text,
                                  "targets": json.dumps(targets, ensure_ascii=False)},
                            files={"image": ("detected.jpg", jpg, "image/jpeg")},
                            headers=self.headers)
        print(f"[edge] {title} -> {res.status_code}")
```

---

## 6. 계약 변경 제안

계약(인터페이스)은 바꿀 것이 없다. A1·A2와 Post 객체의 필드·형태는 이 설계로 그대로 맞출 수 있다. E-6 ~ E-8은 엣지 안에서만 바뀌고, 서버가 받는 내용(사진이 감시 영역만큼 잘려 있다는 점 말고는)은 같다.

### 6.1 떠난 뒤 대기 시간 — 반영 완료

이 설계에서 제안한 "사람이 떠나고 대기 시간(기본 10초)이 지난 뒤 게시" 규칙은 기획 세션이 요구조건 문서에 반영했다(사용자 결정: 10초 대기 반영). 반영된 곳은 `docs/idea4_requirements.md`의 3.1절 용어(어질러진 물건, 대기 시간), 3.2절 동작 흐름 1, 3.3절 어질러짐 기준, 3.4절 E-7, 7.2절 1단계 2번, 7.3절 첫 문단과 T4(약 40초)다. 남은 제안은 없다.

대기 시간은 오검출 대책이 아니라 E-7이 정한 게시 시점 규칙이다. 연속 프레임 확인 같은 다른 대책은 두지 않는다(고정된 결정 8).

### 6.2 여러 가정 관리와의 관계

서버가 여러 가정을 나눠 관리하도록 계약이 바뀌었지만(고정된 결정 10) 엣지는 바뀌는 것이 없다. 엣지는 그 가정의 `edge` 역할 계정으로 A1 토큰을 받고, 서버가 토큰으로 가정을 정한다. A2 요청에 가정을 따로 적지 않는다.

허용 목록 기본값 12종은 계약의 "정리 대상이 되는 종류"와 같다(4.1절).

### 6.3 제목의 식별 문자열 — 제안

- **무엇을**: 설정의 `tag`가 있으면 `title`을 `[tag] book 2, cup 1` 형태로 보낸다(2.4절). 계약의 `title` 설명과 E-4의 제목 예시에 이 접두어를 허용하는 문구를 더한다.
- **왜**: 같은 게시물이 엣지 콘솔, 서버 게시 화면, 앱 목록에 모두 보이는 것을 증빙하기 위해서다.
- **영향**: `targets`가 그대로이므로 알림과 완료 판정은 달라지지 않는다. `tag`를 비우면 지금까지의 제목과 같다.
