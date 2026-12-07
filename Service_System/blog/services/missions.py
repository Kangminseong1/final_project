from django.db.models import Q, Sum
from django.utils import timezone
from PIL import Image

from ..models import Post
from ..scope import current_detection, family_of, todo_missions


def create_mission(family):
    post = current_detection(family)
    post.status = 'todo'
    post.save()
    return post


def complete_mission(mission, child, photo):
    from ..detection import count_objects   # 첫 A8 때 한 번만 cv2와 모델을 읽는다
    with Image.open(photo) as image:
        counts = count_objects(image)
    detected = {name: counts.get(name, 0) for name in mission.targets}
    matched = all(detected[name] >= count for name, count in mission.targets.items())
    if matched:
        mission.status = 'done'
        mission.completed_date = timezone.now()
        mission.completed_by = child
        mission.save()
    return matched, detected


def cancel_mission(mission):
    current = current_detection(mission.family)
    if current is None:
        mission.status = 'detected'
        mission.save()
        return mission
    mission.image.delete(save=False)
    mission.delete()
    return current


def summary_of(user):
    stamps = Post.objects.filter(completed_by=user).aggregate(
        total=Sum('reward_points'),
        today=Sum('reward_points', filter=Q(completed_date__date=timezone.localdate())),
    )
    return {
        'todo_count': todo_missions(family_of(user)).count(),
        'today_stamps': stamps['today'] or 0,
        'total_stamps': stamps['total'] or 0,
    }
