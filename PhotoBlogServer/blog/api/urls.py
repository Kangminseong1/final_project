from django.urls import path
from rest_framework import routers

from . import board, missions, posts

router = routers.SimpleRouter()
router.register('Post', posts.PostViewSet, basename='post')     # A2·A3·A4

urlpatterns = [
    path('alert/', board.alert, name='alert'),                   # A6
    path('summary/', board.summary, name='summary'),             # A9
    path('mission/', missions.mission_create, name='mission'),   # A7
    path('Post/<int:pk>/complete/', missions.mission_complete, name='mission-complete'),  # A8
    *router.urls,
]
