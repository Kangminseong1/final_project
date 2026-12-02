from rest_framework.decorators import api_view, permission_classes
from rest_framework.response import Response

from ..scope import family_of
from ..services.missions import create_mission
from .permissions import IsEducator
from .serializers import PostSerializer


@api_view(['POST'])
@permission_classes([IsEducator])
def mission_create(request):
    post = create_mission(family_of(request.user))
    return Response(PostSerializer(post, context={'request': request}).data, status=201)
