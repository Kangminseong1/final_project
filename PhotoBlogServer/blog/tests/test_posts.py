import json
import os

from django.conf import settings
from django.contrib.auth.models import User
from rest_framework.authtoken.models import Token
from rest_framework.test import APIClient

from blog.models import Post
from .base import BaseTestCase, make_jpeg

URL = '/api_root/Post/'


def client_of(user):
    client = APIClient()
    client.credentials(HTTP_AUTHORIZATION='Token ' + Token.objects.get(user=user).key)
    return client


def publish(client, targets):
    return client.post(URL, {'title': 'book 2', 'text': '감지', 'image': make_jpeg(),
                             'targets': json.dumps(targets)}, format='multipart')


class AuthTests(BaseTestCase):
    def test_no_token_is_401(self):
        self.assertEqual(APIClient().get(URL).status_code, 401)

    def test_patch_is_405_and_no_label_or_family(self):
        publish(client_of(self.edge_a), {'book': 2})
        post = Post.objects.get()
        client = client_of(self.educator_a)
        self.assertEqual(client.patch(f'{URL}{post.id}/', {'title': 'x'}).status_code, 405)
        body = client.get(f'{URL}{post.id}/').json()
        self.assertNotIn('label', body)
        self.assertNotIn('family', body)


class RoleTests(BaseTestCase):
    def test_educator_and_child_cannot_publish(self):
        for user in (self.educator_a, self.child_a):
            self.assertEqual(publish(client_of(user), {'book': 2}).status_code, 403)

    def test_edge_cannot_read(self):
        publish(client_of(self.edge_a), {'book': 2})
        post = Post.objects.get()
        client = client_of(self.edge_a)
        self.assertEqual(client.get(URL).status_code, 403)
        self.assertEqual(client.get(f'{URL}{post.id}/').status_code, 403)

    def test_operator_and_account_without_family_cannot_read(self):
        outsider = User.objects.create_user('outsider')
        Token.objects.create(user=outsider)
        for user in (self.operator, outsider):
            Token.objects.get_or_create(user=user)
            self.assertEqual(client_of(user).get(URL).status_code, 403)


class PublishTests(BaseTestCase):
    def test_create_then_overwrite(self):
        edge = client_of(self.edge_a)
        first = publish(edge, {'book': 2})
        self.assertEqual(first.status_code, 201)
        body = first.json()
        self.assertEqual(body['status'], 'detected')
        self.assertEqual(body['targets'], {'book': 2})
        old_path = Post.objects.get().image.path
        self.assertTrue(os.path.exists(old_path))

        second = publish(edge, {'book': 2, 'cup': 1})
        self.assertEqual(second.status_code, 200)
        self.assertEqual(second.json()['id'], body['id'])
        self.assertEqual(second.json()['targets'], {'book': 2, 'cup': 1})
        self.assertFalse(os.path.exists(old_path))
        self.assertTrue(Post.objects.get().image.path.startswith(str(settings.MEDIA_ROOT)))

        listed = client_of(self.educator_a).get(URL, {'status': 'detected'}).json()
        self.assertEqual(len(listed), 1)
        self.assertEqual(Post.objects.count(), 1)
        self.assertEqual(Post.objects.get().family, self.family_a)


class FamilyScopeTests(BaseTestCase):
    def test_other_family_cannot_see_posts(self):
        publish(client_of(self.edge_a), {'book': 2})
        post = Post.objects.get()
        educator_b = client_of(self.educator_b)
        self.assertEqual(educator_b.get(URL).json(), [])
        self.assertEqual(educator_b.get(f'{URL}{post.id}/').status_code, 404)
        self.assertEqual(client_of(self.educator_a).get(f'{URL}{post.id}/').status_code, 200)
