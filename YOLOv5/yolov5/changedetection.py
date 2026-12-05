import json
import pathlib
import time
import cv2
import requests

class ChangeDetection:
    def __init__(self, names):
        config_path = pathlib.Path(__file__).parent / "edge_config.json"
        with open(config_path, encoding="utf-8") as f:
            cfg = json.load(f)
        self.host = cfg["host"]
        self.allowed_classes = set(cfg["allowed_classes"])
        self.roi = cfg.get("roi", [0.0, 0.0, 1.0, 1.0])
        self.leave_delay = cfg.get("leave_delay_sec", 10)
        self.tag = cfg.get("tag", "")              # 제목 앞에 붙이는 식별 문자열. 비우면 붙이지 않는다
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
        if self.tag:
            title = f"[{self.tag}] {title}"
        h, w = crop.shape[:2]                               # 3.3절 E-8
        if w > 640:
            crop = cv2.resize(crop, (640, round(h * 640 / w)), interpolation=cv2.INTER_AREA)
        jpg = cv2.imencode(".jpg", crop)[1].tobytes()
        res = requests.post(self.host + "/api_root/Post/",
                            data={"title": title, "text": text,
                                  "targets": json.dumps(targets, ensure_ascii=False)},
                            files={"image": ("detected.jpg", jpg, "image/jpeg")},
                            headers=self.headers)
        post = res.json() if res.ok else {}                 # 게시 증빙: 시각·경로·서버·게시물 번호
        print(f"[edge] {time.strftime('%Y-%m-%d %H:%M:%S')}  {pathlib.Path(__file__).resolve()}")
        print(f"[edge] {self.host}  post #{post.get('id', '-')}  \"{title}\" -> {res.status_code}"
              f"  published {str(post.get('published_date', '-'))[:19]}")
