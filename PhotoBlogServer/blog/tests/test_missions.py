import os
import sys
import types
from collections import Counter
from unittest.mock import patch

from blog.models import Post
from .base import BaseTestCase, make_jpeg
from .test_posts import client_of, publish

MISSION = '/api_root/mission/'
TARGETS = {'book': 2, 'cup': 1}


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


def fake_detection(counts):
    """실제 cv2·모델을 적재하지 않도록 가짜 blog.detection을 끼워 넣는다."""
    module = types.ModuleType('blog.detection')
    module.count_objects = lambda image: Counter(counts)
    return patch.dict(sys.modules, {'blog.detection': module})


class CompleteTests(BaseTestCase):
    def setUp(self):
        publish(client_of(self.edge_a), TARGETS)
        self.mission = client_of(self.educator_a).post(MISSION).json()
        self.url = f"/api_root/Post/{self.mission['id']}/complete/"

    def complete(self, user, counts):
        with fake_detection(counts):
            return client_of(user).post(self.url, {'image': make_jpeg()}, format='multipart')

    def test_only_child_can_complete(self):
        for user in (self.educator_a, self.edge_a):
            self.assertEqual(self.complete(user, TARGETS).status_code, 403)

    def test_other_family_child_gets_404(self):
        self.assertEqual(self.complete(self.child_b, TARGETS).status_code, 404)

    def test_not_matched_stays_todo(self):
        response = self.complete(self.child_a, {'book': 2, 'person': 1})
        self.assertEqual(response.status_code, 200)
        self.assertEqual(response.json(), {'matched': False, 'detected': {'book': 2, 'cup': 0},
                                           'targets': TARGETS, 'status': 'todo'})
        self.assertEqual(Post.objects.get(id=self.mission['id']).status, 'todo')

    def test_matched_marks_done_and_gives_stamp(self):
        response = self.complete(self.child_a, {'book': 3, 'cup': 1})
        self.assertEqual(response.status_code, 200)
        self.assertTrue(response.json()['matched'])
        self.assertEqual(response.json()['status'], 'done')
        done = Post.objects.get(id=self.mission['id'])
        self.assertEqual(done.status, 'done')
        self.assertIsNotNone(done.completed_date)
        self.assertEqual(done.completed_by, self.child_a)
        summary = client_of(self.child_a).get('/api_root/summary/').json()
        self.assertEqual((summary['today_stamps'], summary['total_stamps'], summary['todo_count']),
                         (1, 1, 0))


class CancelTests(BaseTestCase):
    def setUp(self):
        self.edge = client_of(self.edge_a)
        self.educator = client_of(self.educator_a)
        publish(self.edge, {'book': 3})
        self.mission = self.educator.post(MISSION).json()
        self.url = f"/api_root/Post/{self.mission['id']}/cancel/"

    def todo_count(self):
        return client_of(self.child_a).get('/api_root/summary/').json()

    def test_only_educator_can_cancel(self):
        for user in (self.child_a, self.edge_a):
            self.assertEqual(client_of(user).post(self.url).status_code, 403)

    def test_other_family_educator_gets_404(self):
        self.assertEqual(client_of(self.educator_b).post(self.url).status_code, 404)

    def test_cancel_without_detected_restores_mission(self):
        self.assertEqual(self.todo_count()['todo_count'], 1)
        response = self.educator.post(self.url)
        self.assertEqual(response.status_code, 200)
        self.assertEqual(response.json()['id'], self.mission['id'])
        self.assertEqual(response.json()['status'], 'detected')
        alerts = self.educator.get('/api_root/alert/').json()
        self.assertEqual(len(alerts), 1)
        self.assertEqual(alerts[0]['post_id'], self.mission['id'])
        summary = self.todo_count()
        self.assertEqual((summary['todo_count'], summary['total_stamps']), (0, 0))

    def test_cancel_with_detected_deletes_mission(self):
        mission = Post.objects.get(id=self.mission['id'])
        path = mission.image.path
        self.assertTrue(os.path.exists(path))
        newer = publish(self.edge, {'book': 3}).json()
        self.assertNotEqual(newer['id'], self.mission['id'])

        response = self.educator.post(self.url)
        self.assertEqual(response.status_code, 200)
        self.assertEqual(response.json()['id'], newer['id'])
        self.assertFalse(Post.objects.filter(id=self.mission['id']).exists())
        self.assertFalse(os.path.exists(path))
        self.assertEqual(len(self.educator.get('/api_root/Post/?status=detected').json()), 1)
        summary = self.todo_count()
        self.assertEqual((summary['todo_count'], summary['total_stamps']), (0, 0))
