from rest_framework import routers

from . import posts

router = routers.SimpleRouter()
router.register('Post', posts.PostViewSet, basename='post')     # A2·A3·A4

urlpatterns = router.urls
