from django.db.models import Q, Sum
from django.utils import timezone

from ..models import Post
from ..scope import current_detection, family_of, todo_missions


def create_mission(family):
    post = current_detection(family)
    post.status = 'todo'
    post.save()
    return post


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
