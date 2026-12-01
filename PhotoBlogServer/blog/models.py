from django.db import models
from django.utils import timezone


class Family(models.Model):
    name = models.CharField(max_length=50)

    def __str__(self):
        return self.name


class Profile(models.Model):
    ROLE_CHOICES = [
        ('educator', '교육자'),
        ('child', '아이'),
        ('edge', '엣지'),
    ]
    user = models.OneToOneField('auth.User', on_delete=models.CASCADE, related_name='profile')
    family = models.ForeignKey(Family, on_delete=models.CASCADE, related_name='members')
    role = models.CharField(max_length=10, choices=ROLE_CHOICES)

    class Meta:
        constraints = [
            models.UniqueConstraint(fields=['family', 'role'], name='one_role_per_family'),
        ]


class Post(models.Model):
    STATUS_CHOICES = [
        ('detected', '감지'),
        ('todo', '정리 필요'),
        ('done', '정리 완료'),
    ]
    NEWEST_FIRST = ('-published_date', '-id')       # 목록 정렬 기준 (API·서버 관리 화면 공통)

    author = models.ForeignKey('auth.User', on_delete=models.CASCADE)
    title = models.CharField(max_length=200)
    text = models.TextField()
    created_date = models.DateTimeField(default=timezone.now)
    published_date = models.DateTimeField(blank=True, null=True)
    image = models.ImageField(upload_to='images/%Y/%m/%d/', default='images/default_error.png')
    family = models.ForeignKey(Family, on_delete=models.CASCADE, blank=True, null=True,
                               related_name='posts')
    status = models.CharField(max_length=10, choices=STATUS_CHOICES, default='detected')
    targets = models.JSONField(default=dict, blank=True)
    reward_points = models.PositiveIntegerField(default=1)
    completed_date = models.DateTimeField(blank=True, null=True)
    completed_by = models.ForeignKey('auth.User', on_delete=models.SET_NULL, blank=True, null=True,
                                     related_name='completed_posts')

    def targets_text(self):
        return ', '.join(f'{name} {count}' for name, count in sorted(self.targets.items()))
    targets_text.short_description = '정리 대상'

    def __str__(self):
        return self.title
