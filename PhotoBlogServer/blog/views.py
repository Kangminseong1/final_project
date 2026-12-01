import cv2
import numpy as np
from django.conf import settings
from django.http import JsonResponse
from django.shortcuts import render, get_object_or_404, redirect
from django.utils import timezone
from django.views.decorators.csrf import csrf_exempt
from PIL import Image, ImageOps
from .models import Post
from .forms import PostForm
from rest_framework import viewsets
from .serializers import PostSerializer

YOLO_DIR = settings.BASE_DIR / 'yolov5'
yolo_net = cv2.dnn.readNetFromONNX(str(YOLO_DIR / 'yolov5s.onnx'))
YOLO_NAMES = (YOLO_DIR / 'coco.names').read_text().splitlines()
MAX_FRAME = 1280

def post_list(request):
    posts = Post.objects.filter(
        published_date__lte=timezone.now()
    ).order_by('published_date')
    return render(request, 'blog/post_list.html', {'posts': posts})

def post_detail(request, pk):
    post = get_object_or_404(Post, pk=pk)
    return render(request, 'blog/post_detail.html', {'post': post})

def post_new(request):
    if request.method == "POST":
        form = PostForm(request.POST)
        if form.is_valid():
            post = form.save(commit=False)
            post.author = request.user
            post.published_date = timezone.now()
            post.save()
            return redirect('post_detail', pk=post.pk)
    else:
        form = PostForm()
    return render(request, 'blog/post_edit.html', {'form': form})

def post_edit(request, pk):
    post = get_object_or_404(Post, pk=pk)
    if request.method == "POST":
        form = PostForm(request.POST, instance=post)
        if form.is_valid():
            post = form.save(commit=False)
            post.author = request.user
            post.published_date = timezone.now()
            post.save()
            return redirect('post_detail', pk=post.pk)
    else:
        form = PostForm(instance=post)
    return render(request, 'blog/post_edit.html', {'form': form})

def js_test(request):
    return render(request, 'blog/js_test.html', {})

def letterbox(image, size=640):
    image = image.convert('RGB')
    scale = size / max(image.size)
    image = image.resize((round(image.width * scale), round(image.height * scale)))
    canvas = Image.new('RGB', (size, size), (114, 114, 114))
    canvas.paste(image, ((size - image.width) // 2, (size - image.height) // 2))
    return canvas

def detect_labels(image):
    blob = cv2.dnn.blobFromImage(np.array(letterbox(image)), 1 / 255, (640, 640))
    yolo_net.setInput(blob)
    out = yolo_net.forward()[0]
    scores = out[:, 5:] * out[:, 4:5]
    classes = scores.argmax(1)[scores.max(1) > 0.35]
    return {YOLO_NAMES[c] for c in classes} or {'none'}

@csrf_exempt
def receive_frame(request):
    post = get_object_or_404(Post, pk=request.POST['post_id'])

    if post.label == 'none':
        return JsonResponse({'matched': True})
    frame_labels = detect_labels(Image.open(request.FILES['image']))

    return JsonResponse({'matched': bool(frame_labels & set(post.label.split(',')))})

class IntruderImage(viewsets.ModelViewSet):
    queryset = Post.objects.all()
    serializer_class = PostSerializer

    def perform_create(self, serializer):
        post = serializer.save()
        with Image.open(post.image.path) as original:
            image = ImageOps.exif_transpose(original)
        if max(image.size) > MAX_FRAME:
            image.thumbnail((MAX_FRAME, MAX_FRAME))
            image.save(post.image.path, quality=90)
        post.label = ','.join(sorted(detect_labels(image)))
        post.save()