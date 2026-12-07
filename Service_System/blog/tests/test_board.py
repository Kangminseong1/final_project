from django.utils import timezone

from blog.models import Post
from .base import BaseTestCase
from .test_posts import client_of, publish

ALERT = '/api_root/alert/'
SUMMARY = '/api_root/summary/'


class RoleTests(BaseTestCase):
    def test_alert_is_educator_only(self):
        self.assertEqual(client_of(self.educator_a).get(ALERT).status_code, 200)
        for user in (self.child_a, self.edge_a):
            self.assertEqual(client_of(user).get(ALERT).status_code, 403)

    def test_summary_roles_and_role_value(self):
        self.assertEqual(client_of(self.edge_a).get(SUMMARY).status_code, 403)
        self.assertEqual(client_of(self.child_a).get(SUMMARY).json()['role'], 'child')
        self.assertEqual(client_of(self.educator_a).get(SUMMARY).json()['role'], 'educator')


class AlertTests(BaseTestCase):
    def test_empty_is_empty(self):
        publish(client_of(self.edge_a), {})
        self.assertEqual(client_of(self.educator_a).get(ALERT).json(), [])

    def test_below_threshold_is_shown_without_notify(self):
        publish(client_of(self.edge_a), {'book': 1, 'cup': 1})
        alerts = client_of(self.educator_a).get(ALERT).json()
        self.assertEqual(len(alerts), 1)
        self.assertEqual((alerts[0]['total'], alerts[0]['notify']), (2, False))

    def test_total_three_gives_one_alert(self):
        publish(client_of(self.edge_a), {'book': 2, 'cup': 1})
        post = Post.objects.get()
        alerts = client_of(self.educator_a).get(ALERT).json()
        self.assertEqual(len(alerts), 1)
        self.assertEqual(set(alerts[0]),
                         {'post_id', 'targets', 'total', 'notify', 'image', 'detected_date'})
        self.assertEqual(alerts[0]['post_id'], post.id)
        self.assertEqual(alerts[0]['targets'], {'book': 2, 'cup': 1})
        self.assertEqual((alerts[0]['total'], alerts[0]['notify']), (3, True))

    def test_alert_comes_back_after_mission_done(self):
        edge, educator = client_of(self.edge_a), client_of(self.educator_a)
        publish(edge, {'book': 4})
        educator.post('/api_root/mission/')
        publish(edge, {'book': 3})
        self.assertEqual(educator.get(ALERT).json(), [])
        Post.objects.filter(status='todo').update(status='done')
        self.assertEqual(len(educator.get(ALERT).json()), 1)


class SummaryTests(BaseTestCase):
    def test_stamps_of_child(self):
        Post.objects.create(family=self.family_a, author=self.edge_a, title='a', text='a',
                            status='done', completed_by=self.child_a,
                            completed_date=timezone.now(), published_date=timezone.now())
        Post.objects.create(family=self.family_a, author=self.edge_a, title='b', text='b',
                            status='done', completed_by=self.child_a, reward_points=2,
                            completed_date=timezone.now() - timezone.timedelta(days=3),
                            published_date=timezone.now())
        body = client_of(self.child_a).get(SUMMARY).json()
        self.assertEqual((body['today_stamps'], body['total_stamps']), (1, 3))
        self.assertEqual(client_of(self.educator_a).get(SUMMARY).json()['total_stamps'], 0)


class FamilyScopeTests(BaseTestCase):
    def test_other_family_sees_nothing(self):
        publish(client_of(self.edge_a), {'book': 3})
        client_of(self.educator_a).post('/api_root/mission/')
        educator_b = client_of(self.educator_b)
        self.assertEqual(educator_b.get(ALERT).json(), [])
        self.assertEqual(educator_b.get(SUMMARY).json()['todo_count'], 0)
        self.assertEqual(client_of(self.educator_a).get(SUMMARY).json()['todo_count'], 1)
