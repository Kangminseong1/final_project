from blog.models import Post
from .base import BaseTestCase
from .test_posts import client_of, publish

MISSION = '/api_root/mission/'


class RoleTests(BaseTestCase):
    def test_child_and_edge_cannot_create_mission(self):
        for user in (self.child_a, self.edge_a):
            self.assertEqual(client_of(user).post(MISSION).status_code, 403)


class CreateTests(BaseTestCase):
    def test_create_then_edge_posts_new_detected(self):
        edge, educator = client_of(self.edge_a), client_of(self.educator_a)
        publish(edge, {'book': 2, 'cup': 1})
        detected = Post.objects.get()

        response = educator.post(MISSION)
        self.assertEqual(response.status_code, 201)
        mission = response.json()
        self.assertEqual(mission['id'], detected.id)
        self.assertEqual(mission['status'], 'todo')
        self.assertEqual(educator.get('/api_root/alert/').json(), [])

        again = publish(edge, {'book': 1})
        self.assertEqual(again.status_code, 201)
        self.assertNotEqual(again.json()['id'], mission['id'])
        self.assertEqual(again.json()['status'], 'detected')
        kept = Post.objects.get(id=mission['id'])
        self.assertEqual(kept.status, 'todo')
        self.assertEqual(kept.targets, {'book': 2, 'cup': 1})
        self.assertEqual(kept.image.name, detected.image.name)
