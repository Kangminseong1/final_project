from .models import Post


def profile_of(user):
    return getattr(user, 'profile', None)          # 운영자·가정 없는 계정은 None


def family_of(user):
    return user.profile.family


def posts_of(family):
    return Post.objects.filter(family=family).order_by(*Post.NEWEST_FIRST)


def current_detection(family):
    return Post.objects.filter(family=family, status='detected').first()


def todo_missions(family):
    return Post.objects.filter(family=family, status='todo')
