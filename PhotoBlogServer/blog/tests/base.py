import io
import secrets
import tempfile

from django.contrib.auth.models import User
from django.core.files.uploadedfile import SimpleUploadedFile
from django.test import TestCase, override_settings
from PIL import Image
from rest_framework.authtoken.models import Token

from blog.models import Family, Profile

PASSWORD = secrets.token_urlsafe(12)


def make_jpeg(name='test.jpg'):
    buf = io.BytesIO()
    Image.new('RGB', (8, 8), (200, 100, 50)).save(buf, 'JPEG')
    return SimpleUploadedFile(name, buf.getvalue(), content_type='image/jpeg')


def make_member(username, family, role):
    user = User.objects.create_user(username, password=PASSWORD)
    Profile.objects.create(user=user, family=family, role=role)
    Token.objects.create(user=user)
    return user


@override_settings(MEDIA_ROOT=tempfile.mkdtemp())
class BaseTestCase(TestCase):
    @classmethod
    def setUpTestData(cls):
        cls.family_a = Family.objects.create(name='가정A')
        cls.educator_a = make_member('educator_a', cls.family_a, 'educator')
        cls.child_a = make_member('child_a', cls.family_a, 'child')
        cls.edge_a = make_member('edge_a', cls.family_a, 'edge')

        cls.family_b = Family.objects.create(name='가정B')
        cls.educator_b = make_member('educator_b', cls.family_b, 'educator')
        cls.child_b = make_member('child_b', cls.family_b, 'child')

        cls.operator = User.objects.create_superuser('operator', password=PASSWORD)
