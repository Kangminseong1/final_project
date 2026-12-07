from django.urls import path, include
from . import web

urlpatterns = [
    path('', web.post_list, name='post_list'),
    path('post/<int:pk>/', web.post_detail, name='post_detail'),
    path('api_root/', include('blog.api.urls')),
]
