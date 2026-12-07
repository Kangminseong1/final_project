from django.shortcuts import get_object_or_404
from rest_framework.decorators import api_view, permission_classes
from rest_framework.response import Response

from ..scope import family_of, posts_of
from ..services.missions import cancel_mission, complete_mission, create_mission
from .permissions import IsChild, IsEducator
from .serializers import PostSerializer


def mission_of(request, pk):
    return get_object_or_404(posts_of(family_of(request.user)), pk=pk)


@api_view(['POST'])
@permission_classes([IsEducator])
def mission_create(request):
    post = create_mission(family_of(request.user))
    return Response(PostSerializer(post, context={'request': request}).data, status=201)


@api_view(['POST'])
@permission_classes([IsChild])
def mission_complete(request, pk):
    mission = mission_of(request, pk)
    matched, detected = complete_mission(mission, request.user, request.FILES['image'])
    return Response({'matched': matched, 'detected': detected,
                     'targets': mission.targets, 'status': mission.status})


@api_view(['POST'])
@permission_classes([IsEducator])
def mission_cancel(request, pk):
    post = cancel_mission(mission_of(request, pk))
    return Response(PostSerializer(post, context={'request': request}).data)
