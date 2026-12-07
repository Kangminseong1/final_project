from rest_framework import mixins, viewsets
from rest_framework.response import Response

from ..scope import family_of, posts_of
from ..services.detections import save_detection
from .permissions import IsEdge, IsMember
from .serializers import PostSerializer


class PostViewSet(mixins.ListModelMixin,      # A3
                  mixins.RetrieveModelMixin,  # A4
                  mixins.CreateModelMixin,    # A2
                  viewsets.GenericViewSet):
    serializer_class = PostSerializer

    def get_permissions(self):
        return [IsEdge()] if self.action == 'create' else [IsMember()]

    def get_queryset(self):
        posts = posts_of(family_of(self.request.user))
        status_param = self.request.query_params.get('status')
        return posts.filter(status=status_param) if status_param else posts

    def create(self, request, *args, **kwargs):
        serializer = self.get_serializer(data=request.data)
        serializer.is_valid(raise_exception=True)
        post, created = save_detection(family_of(request.user), request.user,
                                       serializer.validated_data)
        return Response(self.get_serializer(post).data, status=201 if created else 200)
