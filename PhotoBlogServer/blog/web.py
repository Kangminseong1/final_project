from django.contrib.admin.views.decorators import staff_member_required
from django.shortcuts import get_object_or_404, render

from .models import Post


@staff_member_required
def post_list(request):
    posts = Post.objects.select_related('family', 'author').order_by(*Post.NEWEST_FIRST)
    return render(request, 'blog/post_list.html', {'posts': posts})


@staff_member_required
def post_detail(request, pk):
    post = get_object_or_404(Post, pk=pk)
    return render(request, 'blog/post_detail.html', {'post': post})
