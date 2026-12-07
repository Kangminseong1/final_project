from rest_framework import serializers

from ..models import Post


class PostSerializer(serializers.ModelSerializer):
    class Meta:
        model = Post
        fields = ('id', 'author', 'title', 'text', 'created_date', 'published_date', 'image',
                  'status', 'targets', 'reward_points', 'completed_date', 'completed_by')
        read_only_fields = ('author', 'created_date', 'published_date', 'status',
                            'reward_points', 'completed_date', 'completed_by')
