from django.core.files.storage import default_storage
from django.utils import timezone

from ..models import Post
from ..scope import current_detection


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
