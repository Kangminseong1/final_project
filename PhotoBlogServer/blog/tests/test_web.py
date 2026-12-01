from django.contrib.auth.models import User
from django.db import IntegrityError, transaction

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
