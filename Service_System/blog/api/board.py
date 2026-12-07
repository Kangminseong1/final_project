from rest_framework.decorators import api_view, permission_classes
from rest_framework.response import Response

from ..scope import family_of, profile_of
from ..services.detections import current_alert
from ..services.missions import summary_of
from .permissions import IsEducator, IsMember
from .serializers import PostSerializer


@api_view(['GET'])
@permission_classes([IsEducator])
def alert(request):
    found = current_alert(family_of(request.user))
    if found is None:
        return Response([])
    post, total, notify = found
    data = PostSerializer(post, context={'request': request}).data
    return Response([{
        'post_id': post.id,
        'targets': post.targets,
        'total': total,
        'notify': notify,
        'image': data['image'],
        'detected_date': data['published_date'],
    }])


@api_view(['GET'])
@permission_classes([IsMember])
def summary(request):
    return Response({**summary_of(request.user), 'role': profile_of(request.user).role})
