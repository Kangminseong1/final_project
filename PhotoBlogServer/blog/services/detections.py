from django.core.files.storage import default_storage
from django.utils import timezone

from ..models import Post
from ..scope import current_detection, todo_missions

ALERT_THRESHOLD = 3     # 이 개수부터 푸시 알림(notify)
DISPLAY_THRESHOLD = 1   # 이 개수부터 교육자 보드에 카드로 보임


def save_detection(family, author, data):
    post = current_detection(family)
    if post is None:
        post = Post.objects.create(family=family, author=author,
                                   published_date=timezone.now(), **data)
        return post, True
    old_image = post.image.name
    for field in ('title', 'text', 'image', 'targets'):
        setattr(post, field, data[field])
    post.published_date = timezone.now()
    post.save()
    default_storage.delete(old_image)
    return post, False


def current_alert(family):
    post = current_detection(family)
    if post is None or todo_missions(family).exists():
        return None
    total = sum(post.targets.values())
    if total < DISPLAY_THRESHOLD:
        return None
    return post, total, total >= ALERT_THRESHOLD
