from collections import Counter

import cv2
import numpy as np
from django.conf import settings
from PIL import Image

YOLO_DIR = settings.BASE_DIR / 'yolov5'
yolo_net = cv2.dnn.readNetFromONNX(str(YOLO_DIR / 'yolov5s.onnx'))
YOLO_NAMES = (YOLO_DIR / 'coco.names').read_text().splitlines()
CONF_THRESHOLD = 0.25
IOU_THRESHOLD = 0.45


def letterbox(image, size=640):
    image = image.convert('RGB')
    scale = size / max(image.size)
    image = image.resize((round(image.width * scale), round(image.height * scale)))
    canvas = Image.new('RGB', (size, size), (114, 114, 114))
    canvas.paste(image, ((size - image.width) // 2, (size - image.height) // 2))
    return canvas


def count_objects(image):
    blob = cv2.dnn.blobFromImage(np.array(letterbox(image)), 1 / 255, (640, 640))
    yolo_net.setInput(blob)
    out = yolo_net.forward()[0]                       # (25200, 85)
    out = out[out[:, 4] > CONF_THRESHOLD]             # objectness로 먼저 거른다
    scores = out[:, 5:] * out[:, 4:5]                 # 클래스 신뢰도 = objectness × 클래스 확률
    class_ids = scores.argmax(1)
    confidences = scores.max(1)
    keep = confidences > CONF_THRESHOLD
    out, class_ids, confidences = out[keep], class_ids[keep], confidences[keep]
    boxes = np.column_stack([out[:, 0] - out[:, 2] / 2,   # 좌상단 x
                             out[:, 1] - out[:, 3] / 2,   # 좌상단 y
                             out[:, 2], out[:, 3]])       # w, h
    indices = cv2.dnn.NMSBoxesBatched(boxes.tolist(), confidences.tolist(), class_ids.tolist(),
                                      CONF_THRESHOLD, IOU_THRESHOLD)
    return Counter(YOLO_NAMES[class_ids[i]] for i in np.array(indices).flatten())
