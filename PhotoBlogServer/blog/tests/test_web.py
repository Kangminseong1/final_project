from django.contrib.auth.models import User
from django.db import IntegrityError, transaction
from django.utils import timezone

from blog.models import Post, Profile
from .base import PASSWORD, BaseTestCase


class AdminTests(BaseTestCase):
    def test_operator_can_open_admin(self):
        self.client.force_login(self.operator)
        self.assertEqual(self.client.get('/admin/').status_code, 200)

    def test_educator_cannot_use_admin(self):
        self.client.force_login(self.educator_a)
        response = self.client.get('/admin/')
        self.assertEqual(response.status_code, 302)
        self.assertIn('/admin/login/', response['Location'])

    def test_operator_sees_user_and_post_lists(self):
        Post.objects.create(author=self.edge_a, family=self.family_a, title='book 2',
                            text='t', targets={'book': 2})
        self.client.force_login(self.operator)
        users = self.client.get('/admin/auth/user/')
        self.assertEqual(users.status_code, 200)
        self.assertContains(users, '가정A')
        self.assertContains(users, '교육자')
        posts = self.client.get('/admin/blog/post/')
        self.assertEqual(posts.status_code, 200)
        self.assertContains(posts, 'book 2')

    def test_second_educator_in_family_is_rejected(self):
        second = User.objects.create_user('educator_a2', password=PASSWORD)
        with self.assertRaises(IntegrityError), transaction.atomic():
            Profile.objects.create(user=second, family=self.family_a, role='educator')


class ServerConsoleTests(BaseTestCase):
    def test_anonymous_goes_to_admin_login(self):
        response = self.client.get('/')
        self.assertEqual(response.status_code, 302)
        self.assertIn('/admin/login/', response['Location'])

    def test_educator_cannot_enter(self):
        self.client.force_login(self.educator_a)
        response = self.client.get('/')
        self.assertEqual(response.status_code, 302)
        self.assertIn('/admin/login/', response['Location'])

    def test_operator_sees_all_families_without_edit_links(self):
        a = Post.objects.create(author=self.edge_a, family=self.family_a, title='book 2',
                                text='t', targets={'book': 2}, published_date=timezone.now())
        b = Post.objects.create(author=self.educator_b, family=self.family_b, title='cup 1',
                                text='t', targets={'cup': 1}, status='todo')
        Post.objects.create(author=self.operator, title='old post', text='t')
        self.client.force_login(self.operator)
        response = self.client.get('/')
        self.assertEqual(response.status_code, 200)
        for text in ('가정A', '가정B', '가정 없음', 'book 2', 'cup 1', 'old post', '정리 필요'):
            self.assertContains(response, text)
        published = timezone.localtime(a.published_date).strftime('%Y-%m-%d %H:%M:%S')
        for text in (f'게시 시각 {published}', f'게시 계정 {self.edge_a.username}', f'게시물 #{a.pk}'):
            self.assertContains(response, text)
        self.assertNotContains(response, '/post/new/')
        self.assertNotContains(response, '/edit/')
        self.assertEqual(self.client.get(f'/post/{a.pk}/').status_code, 200)
        self.assertEqual(self.client.get(f'/post/{b.pk}/').status_code, 200)

    def test_removed_paths_are_404(self):
        self.client.force_login(self.operator)
        for path in ('/post/new/', '/js_test/', '/api_root/', '/login/', '/frame/'):
            self.assertEqual(self.client.get(path).status_code, 404, path)
