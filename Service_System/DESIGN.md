# 서버 세부 설계 (`Service_System`)

정리정돈 습관 게임의 서버를 어떻게 만들지 정한 문서다. 무엇을 만들지는 [루트 CLAUDE.md](../CLAUDE.md)의 고정된 결정·인터페이스 계약(A1~A10, A5 제외)과 [idea4_requirements.md](../docs/idea4_requirements.md) 3.5절(S-1~S-13)을 따른다. 이 문서는 그 안에서 모델, 모듈 구성, 판정 알고리즘, 권한, 화면 표시를 정한다.

서버는 여러 가정을 나눠 관리한다(고정된 결정 10). 한 가정은 교육자·아이·엣지 계정 하나씩으로 이뤄지고, 모든 처리는 요청한 계정의 가정 안에서 이뤄진다. 그 방식은 2.0과 4장에서 정한다.

서버 코드는 **입구**(요청을 풀고 응답을 만드는 곳), **규칙**(가정 단위 서비스 규칙), **공통**(가정 범위 조회·역할 확인), **데이터**로 나누고, 입구와 규칙은 관련된 기능끼리 묶는다. 모듈 구성과 관계는 6.1·6.2에 있다.

예외 처리(감지 기록이 없을 때의 미션 생성, 없는 게시물, 잘못된 입력, 중복 호출)는 고정된 결정 8에 따라 설계하지 않는다. 아래 흐름은 모두 정상 입력을 전제로 한다.

---

## 0. 요구조건·계약 대응표

| 항목 | 내용 | 다루는 곳 | 모듈 (6.1) |
| :--- | :--- | :--- | :--- |
| S-1 | 토큰이 있어야 응답, 역할에 맞는 API만 허용 | 4.1 인증, 4.2 역할 권한, 4.4 역할별 사용 | `settings`, `api/permissions` |
| S-2 | 토큰 발급 | 2.1 A1 | `mysite/urls` (DRF 기본 뷰) |
| S-3 | `status`·`targets`·`reward_points`·`completed_date`·`completed_by` 추가 | 1.2 Post 모델, 1.3 마이그레이션, 1.4 시리얼라이저 | `models`, `api/serializers` |
| S-4 | 엣지 게시 그대로 저장, 업로드 시 인식 제거, 가정의 `detected` Post 한 건 덮어쓰기(이전 사진 파일 삭제) | 2.2 A2 | `api/posts` → `services/detections` |
| S-5 | 알림 API(진행 중인 미션이 있으면 알리지 않음), 교육자 전용 | 2.6 A6, 4.2 | `api/board` → `services/detections` |
| S-6 | 미션 생성 API, 교육자 전용 | 2.7 A7, 4.2 | `api/missions` → `services/missions` |
| S-7 | 목록 `status` 조건 조회·최신순·새 필드 포함 | 2.3 A3, 1.4 | `api/posts` → `scope` |
| S-8 | 완료 판정·`done` 전환·완료 기록·스탬프, `/frame/` 대체, 아이 전용 | 2.8 A8, 3장 완료 판정, 4.2 | `api/missions` → `services/missions` → `detection` |
| S-9 | 요약 API(남은 미션 수, 스탬프, 역할) | 2.9 A9 | `api/board` → `services/missions` |
| S-10 | 웹 블로그를 운영자 전용 서버 관리 화면으로(모든 가정, 가정 계정은 쓰지 않음, 화면 구성은 나중에), 글 작성·수정 화면 삭제, 관리자 페이지는 운영자 전용·가정과 역할 표시 | 5장 | `web`, `admin` |
| S-11 | 미션 취소 API(교육자 전용, `detected` 없으면 되돌리기·있으면 미션 삭제), 게시물 수정·삭제 API 없음 | 2.10 A10, 2.5, 4.2 | `api/missions` → `services/missions` |
| S-12 | 가정, 계정마다 가정 하나와 역할 하나, 운영자가 관리자 페이지에서 가정과 계정 세 개를 만듦 | 1.1 가정과 역할 모델, 5.4 관리자 페이지 | `models`, `admin` |
| S-13 | 모든 게시물이 가정에 속함, 요청 계정의 가정으로 모든 처리 범위를 정함, 다른 가정 번호는 404 | 1.2 `Post.family`, 2.0 가정 범위, 4.3 | `scope` (모든 입구·규칙이 씀) |
| A1 ~ A4, A6 ~ A10 | 계약 API | 2장의 같은 번호 절 (2.1 ~ 2.4, 2.6 ~ 2.10) | 6.2의 API별 호출 경로 표 |
| A5 (없앰) | 앱의 게시물 수정 없음 (고정된 결정 7) | 2.5 수정 요청을 받지 않는 방식 | `api/posts` |
| `label` 폐기 | 모델·시리얼라이저·관리자에서 제거 | 1.2, 1.3, 1.4, 5.4 | `models` |
| 고정된 결정 9 (가정마다 카메라 한 대) | 구역(`zone`) 없음. 가정 안에서는 카메라 하나 기준 | 2.0, 2.6, 2.7 | `scope.current_detection` |
| 고정된 결정 10 (여러 가정) | 가정·역할 모델, 가정 범위, 역할 권한 | 1.1, 2.0, 4장, 5장 | `models`, `scope`, `api/permissions` |
| 서버 내부 모듈 구성 | 입구·규칙·공통·데이터로 나누고 관련 기능끼리 묶음 | 6.1 모듈 구성, 6.2 모듈 간 관계 | 전체 |
| 불필요한 부분 정리·최적화 | 쓰지 않는 코드·파일 삭제, 모델 지연 적재, 후처리·집계 단축 | 7장(근거), 7.5(반영한 곳) | — |

---

## 1. 모델 변경과 마이그레이션

### 1.1 가정과 역할 (`blog/models.py`) — S-12

가정을 `Family` 모델로 두고, 계정과 가정·역할의 연결은 `Profile` 모델로 둔다.

```python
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
```

| 결정 | 이유 |
| :--- | :--- |
| 계정 정보는 Django 기본 `auth.User`를 그대로 쓰고, 가정·역할은 `Profile`에 둔다 | 사용자 모델을 바꾸려면(`AUTH_USER_MODEL`) 이미 적용된 `auth`·`authtoken`·`admin` 마이그레이션과 DB를 처음부터 다시 만들어야 한다. `Profile`은 마이그레이션 하나로 붙는다. 토큰 발급(A1)과 관리자 페이지 로그인도 그대로 쓴다 |
| `user`는 `OneToOneField` | 계정은 가정 하나, 역할 하나만 가진다(계약). `user.profile`로 바로 읽는다 |
| `(family, role)` 유일 제약 | 한 가정에 역할마다 계정이 하나씩이라는 규칙(교육자 1, 아이 1, 엣지 1)을 DB가 지킨다. 같은 가정에 두 번째 교육자를 넣으려 하면 관리자 페이지가 저장을 거부한다 |
| 운영자 계정에는 `Profile`이 없다 | 운영자는 어느 가정에도 속하지 않는 `superuser`다. API는 쓰지 않고 서버 관리 화면(5.1)과 관리자 페이지(5.4)를 쓴다 |

교육자 구분에 쓰던 `is_staff`는 더 이상 교육자에게 켜지 않는다. `is_staff`와 `superuser`는 운영자에게만 쓴다(계약).

### 1.2 `Post` 모델 (`blog/models.py`)

기존 필드 중 `author`, `title`, `text`, `created_date`, `published_date`, `image`는 그대로 둔다. **`label`은 없앤다.** 서버 인식 결과를 담던 필드이고 계약에서 빠졌으며 `targets`가 대신한다. **`publish()` 메서드도 없앤다.** 웹 작성 화면이 없어졌고 A2가 `published_date`를 직접 채우므로 쓰는 곳이 없다(7장 R5). 아래 필드를 추가한다.

| 필드 | Django 타입 | 옵션 | 이유 |
| :--- | :--- | :--- | :--- |
| `family` | `ForeignKey(Family, on_delete=CASCADE)` | `null=True, blank=True, related_name='posts'` | 게시물이 속한 가정(S-13). API 응답에는 내보내지 않는다. null 허용 이유는 1.3 |
| `status` | `CharField(max_length=10, choices=STATUS_CHOICES)` | `default='detected'` | 값은 계약의 영문, 표시는 한국어 |
| `targets` | `JSONField` | `default=dict, blank=True` | `{종류명: 개수}`를 객체 그대로 저장 |
| `reward_points` | `PositiveIntegerField` | `default=1` | S-3 기본 1 |
| `completed_date` | `DateTimeField` | `null=True, blank=True` | 완료 전에는 null |
| `completed_by` | `ForeignKey('auth.User', on_delete=SET_NULL)` | `null=True, blank=True, related_name='completed_posts'` | `author`와 역참조 이름이 겹치지 않게 함 |

```python
class Post(models.Model):
    STATUS_CHOICES = [
        ('detected', '감지'),
        ('todo', '정리 필요'),
        ('done', '정리 완료'),
    ]
    NEWEST_FIRST = ('-published_date', '-id')       # 목록 정렬 기준 (API·서버 관리 화면 공통)
    # 기존 필드 생략 (label 필드와 publish() 메서드는 삭제, __str__은 유지)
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
```

- `save()`는 덮어쓰지 않는다. 파생 필드가 없어 저장 시 따로 채울 값이 없다. 서버 객체 인식으로 `label`을 채우던 코드도 함께 없앤다(S-4).
- **`targets_text()`**는 서버 관리 화면 목록과 관리자 목록에서 `book 2, cup 1` 형태로 보여주는 표시용 메서드다. API 응답에는 쓰지 않는다.
- `Meta.ordering`은 두지 않는다. 목록 정렬 기준(최신순, 같은 시각이면 `id` 큰 순)은 `NEWEST_FIRST` 한 곳에 두고, 가정 범위 목록(`scope.posts_of`, 2.0)과 운영자의 서버 관리 화면(5.1)이 함께 쓴다.
- 가정을 지우면(`CASCADE`) 그 가정의 계정 연결(`Profile`)과 게시물이 함께 지워진다. 운영자가 관리자 페이지에서만 하는 일이다.

### 1.3 마이그레이션

1. `python manage.py makemigrations blog`로 `0005_...`를 만든다. 내용은 `CreateModel` 2개(`Family`, `Profile`), `Post`의 `AddField` 6개, `RemoveField`(`label`) 1개이며 손으로 고치지 않는다. 새 필드는 모두 기본값이 있거나 null을 허용해 기존 행에 그대로 채워진다(`family=null`, `status='detected'`, `targets={}`, `reward_points=1`, 완료 필드는 null).
2. `python manage.py migrate`로 적용한다. SQLite의 JSON1 확장은 현재 Python 번들에 포함돼 있어 `JSONField`를 그대로 쓸 수 있다.
3. **기존 게시물은 어느 가정에도 속하지 않게 된다(`family=null`).** `Post.family`를 null 허용으로 둔 이유다. 지금 DB의 게시물은 침입 기록 시절의 테스트 데이터라 붙일 가정이 없다. null이 아니게 하면 마이그레이션이 기존 행에 넣을 가정을 요구한다. API의 모든 조회가 가정으로 걸러지므로(2.0) 가정이 없는 게시물은 API에 나오지 않고, 가정마다 `detected` Post가 많아야 한 건이라는 규칙도 깨지지 않는다. 운영자가 쓰는 서버 관리 화면(5.1)과 관리자 페이지에는 보이므로 운영자가 지운다. 새 게시물은 A2가 항상 가정을 채운다.
4. **옛 사진 파일을 지운다(7장 R7).** 관리자 페이지에서 게시물을 지워도 사진 파일은 남는다. `media/images/2026/` 폴더(침입 기록 시절 사진)와 어디서도 참조하지 않는 `media/images/pig.png`를 지운다. `media/images/default_error.png`는 `image` 필드의 기본값이라 남긴다. — 초기 정리에서 삭제함.
5. **기존 계정에는 가정과 역할이 없다.** 기존 엣지 계정이나 테스트 계정은 `Profile`이 없어 API에서 모두 403이 된다(4.2). 운영자가 5.4의 순서로 가정에 넣거나 지운다.

> 초기 정리에서 `db.sqlite3`를 삭제함. 기존 게시물과 계정이 없으므로 3번과 5번의 상황은 생기지 않는다. 구현 후 `migrate`와 `createsuperuser`부터 다시 하고, 가정과 계정은 5.4의 순서로 새로 만든다.

### 1.4 시리얼라이저 (`blog/api/serializers.py`)

```python
class PostSerializer(serializers.ModelSerializer):
    class Meta:
        model = Post
        fields = ('id', 'author', 'title', 'text', 'created_date', 'published_date', 'image',
                  'status', 'targets', 'reward_points', 'completed_date', 'completed_by')
        read_only_fields = ('author', 'created_date', 'published_date', 'status',
                            'reward_points', 'completed_date', 'completed_by')
```

시리얼라이저는 이 하나만 두고 API 입구 묶음(`api/`)이 함께 쓴다. 규칙(`services/`)은 시리얼라이저를 모른다. 쓰기 가능 필드는 A2에서 입력을 검사하는 데만 쓰이고, 검사된 값(`validated_data`)을 규칙에 넘긴다(2.2).

| 구분 | 필드 | 근거 |
| :--- | :--- | :--- |
| 쓰기 가능 (A2 때만) | `title`, `text`, `image`, `targets` | 엣지가 multipart로 보내는 항목. 덮어쓸 때도 이 네 필드가 바뀐다. 미션(`todo`·`done`)이 된 뒤에는 바뀌지 않는다 |
| 읽기 전용 | `author`, `created_date`, `published_date` | 계약상 서버가 토큰 사용자와 받은 시각으로 채운다 |
| 읽기 전용 | `status`, `completed_date`, `completed_by` | A7·A8·A10에서만 바뀐다 |
| 읽기 전용 | `reward_points` | 기본 1. 바꿀 일이 있으면 운영자가 관리자 페이지에서 바꾼다 |
| 내보내지 않음 | `family` | 요청과 응답에 가정을 적지 않는다(계약). 서버가 토큰 계정의 가정으로 채운다(2.2) |

- **`targets`의 JSON 문자열 처리**: A2는 multipart라 `targets`가 `'{"book": 2, "cup": 1}'` 같은 문자열로 온다. DRF `JSONField`는 HTML 폼(QueryDict) 입력이면 값을 JSON 문자열로 보고 `json.loads`로 풀어 dict로 만든다. 따라서 `ModelSerializer`가 만들어 주는 기본 `JSONField`를 그대로 쓰고, 별도 변환 코드는 두지 않는다. 응답에서는 객체로 나간다.
- **`image`**: 요청 컨텍스트가 있으면 DRF가 절대 URL로 내보낸다. 뷰셋은 컨텍스트를 자동으로 넣고, 함수형 뷰는 `context={'request': request}`를 넘긴다.
- **시각**: DRF `DateTimeField`가 `TIME_ZONE='Asia/Seoul'` 기준 ISO 8601(`2026-11-16T10:20:00+09:00` 형태)로 내보낸다.

---

## 2. API별 처리 흐름

각 절의 제목에는 그 API를 맡는 **입구 모듈 → 규칙 모듈**을 적는다. 모듈 전체의 구성과 관계는 6.1·6.2에 있다.

### 2.0 공통 — 라우팅, 입구와 규칙의 역할, 가정 범위

**라우팅.** `mysite/urls.py`는 바꾸지 않는다(`''` → `blog.urls`, `api-token-auth/` → A1). `blog/urls.py`는 웹 경로만 두고 API 경로는 `blog/api/urls.py`에 맡긴다. URL 경로는 계약 그대로다.

```python
# blog/urls.py — 서버 관리 화면 (5장, 화면 구성은 나중에 정함)
urlpatterns = [
    path('', web.post_list, name='post_list'),
    path('post/<int:pk>/', web.post_detail, name='post_detail'),
    path('api_root/', include('blog.api.urls')),
]

# blog/api/urls.py — REST API (계약 A2 ~ A10)
router = routers.SimpleRouter()
router.register('Post', posts.PostViewSet, basename='post')     # A2·A3·A4

urlpatterns = [
    path('alert/', board.alert, name='alert'),                                   # A6
    path('summary/', board.summary, name='summary'),                             # A9
    path('mission/', missions.mission_create, name='mission'),                   # A7
    path('Post/<int:pk>/complete/', missions.mission_complete, name='mission-complete'),  # A8
    path('Post/<int:pk>/cancel/', missions.mission_cancel, name='mission-cancel'),        # A10
    *router.urls,
]
```

- `frame/` 경로와 `receive_frame` 뷰는 삭제한다(계약의 폐기 항목).
- 웹 글 작성·수정 경로 `post/new/`, `post/<int:pk>/edit/`도 삭제한다(S-10, 5.3).
- 연습용 페이지 `js_test/` 경로와 `js_test` 뷰도 삭제한다(7장 R2).
- 서버 관리 화면은 로그인 경로를 따로 두지 않고 관리자 페이지의 로그인·로그아웃을 쓴다(5.1).
- 라우터는 `DefaultRouter` 대신 **`SimpleRouter`**를 쓴다(7장 R8). `DefaultRouter`가 덧붙이던 API 루트 화면(`/api_root/`)과 `.json` 같은 형식 접미사 경로는 계약에 없고 어느 파트도 부르지 않는다.
- **A8·A10은 뷰셋 액션이 아니라 `api/missions.py`의 함수형 뷰로 두고 경로를 직접 적는다.** 경로는 `/api_root/Post/<id>/complete/`, `/cancel/` 그대로다. 미션 생명주기(A7·A8·A10)의 입구를 한 모듈에 모으기 위해서다. 라우터는 이 두 경로를 만들지 않으므로 겹치지 않는다.
- 게시물 뷰셋(`PostViewSet`)은 `ModelViewSet` 대신 `GenericViewSet`에 목록·조회·생성 믹스인만 섞어 만든다. 수정·삭제 액션이 처음부터 없으므로 라우터가 `PATCH`·`PUT`·`DELETE` 경로를 만들지 않는다(2.5).

**입구와 규칙이 하는 일.**

| 층 | 하는 일 | 하지 않는 일 |
| :--- | :--- | :--- |
| 입구 (`api/*`, `web`, `admin`) | 들어오는 사람 검사(API는 역할 4.2, 웹·관리자는 운영자 여부), 요청 풀기(시리얼라이저 검사, 업로드 파일 꺼내기), API는 요청 계정의 가정 구하기와 `<id>`로 가정 안의 Post 고르기, 규칙 함수 부르기, 응답 만들기 | 상태를 바꾸는 판단(덮어쓸지, 알릴지, 완료인지, 취소를 어떻게 할지) |
| 규칙 (`services/*`) | 가정 단위 서비스 규칙. 가정·계정·Post를 받아 판단하고 저장한 뒤 결과(Post, 값)를 돌려준다 | DRF·HTTP 다루기(요청·응답·시리얼라이저·상태 코드). 다른 규칙 모듈 부르기 |

**가정 범위를 거는 방식 (S-13).** 가정 범위와 여러 규칙이 함께 찾는 조회는 `blog/scope.py` 한 곳에 둔다.

```python
# blog/scope.py
def profile_of(user):
    return getattr(user, 'profile', None)          # 운영자·가정 없는 계정은 None


def family_of(user):
    return user.profile.family


def posts_of(family):
    return Post.objects.filter(family=family).order_by(*Post.NEWEST_FIRST)


def current_detection(family):
    return Post.objects.filter(family=family, status='detected').first()


def todo_missions(family):
    return Post.objects.filter(family=family, status='todo')
```

- 요청한 계정의 가정은 `family_of(request.user)` 하나로 구한다. 역할 권한(4.2)을 먼저 통과해야 뷰가 실행되므로, 뷰 안에서는 항상 `Profile`이 있다.
- **API에서 Post를 읽는 모든 쿼리는 `scope`의 세 함수 중 하나에서 시작한다.** 목록·상세·`<id>` 고르기는 `posts_of(family)`, "가정의 현재 `detected` Post"는 `current_detection(family)`(A2·A6·A7·A10이 공통으로 찾음), 진행 중인 미션은 `todo_missions(family)`(A6의 알림 억제와 A9의 `todo_count`가 공통으로 씀)다. 예외는 스탬프 집계뿐이다. `completed_by=계정`으로 찾으므로 원래 계정 단위다(2.9).
- `<id>`를 받는 A4는 뷰셋의 `get_object()`가, A8·A10은 `get_object_or_404(posts_of(family), pk=pk)`가 고른다. 둘 다 가정 안에서만 찾으므로 **다른 가정의 Post 번호는 찾지 못해 404**가 된다. 따로 검사하는 코드를 두지 않는다.
- 게시물을 만들 때(A2)는 엣지 계정의 가정을 `family`로 채운다. 요청에 가정을 적지 않는다.
- 이 방식으로 "`detected` Post는 가정마다 많아야 한 건", 알림, 미션 생성, 취소, 목록, `todo_count`가 모두 가정 단위가 된다. 운영자가 쓰는 서버 관리 화면(5.1)과 관리자 페이지(5.4)는 모든 가정을 다루므로 가정 범위를 걸지 않는다.

### 2.1 A1 `POST /api-token-auth/` — `mysite/urls`(DRF 기본 뷰) — S-2

- 기존 `obtain_auth_token`을 그대로 쓴다. `mysite/urls.py`는 바꾸지 않는다. 규칙 모듈은 쓰지 않는다.
- 이 뷰는 자체적으로 인증·권한 클래스를 비워 두었으므로 4.1의 전역 설정과 상관없이 토큰 없이 호출된다. 역할도 보지 않으므로 세 역할 모두 토큰을 받는다.
- 사용자마다 토큰 1개가 만들어지고 이후 같은 토큰을 돌려준다. 계정은 운영자가 관리자 페이지에서 만든다(5.4).

### 2.2 A2 `POST /api_root/Post/` (엣지) — `api/posts` → `services/detections` — S-4, S-13

입구 (`api/posts.py`):

```python
class PostViewSet(mixins.ListModelMixin,      # A3
                  mixins.RetrieveModelMixin,  # A4
                  mixins.CreateModelMixin,    # A2
                  viewsets.GenericViewSet):
    serializer_class = PostSerializer

    def get_permissions(self):                                         # 4.2
        return [IsEdge()] if self.action == 'create' else [IsMember()]

    def get_queryset(self): ...                                        # 2.3

    def create(self, request, *args, **kwargs):
        serializer = self.get_serializer(data=request.data)
        serializer.is_valid(raise_exception=True)
        post, created = save_detection(family_of(request.user), request.user,
                                       serializer.validated_data)
        return Response(self.get_serializer(post).data, status=201 if created else 200)
```

규칙 (`services/detections.py`):

```python
def save_detection(family, author, data):
    post = current_detection(family)
    if post is None:
        post = Post.objects.create(family=family, author=author,
                                   published_date=timezone.now(), **data)
        return post, True
    old_image = post.image.name
    for field in ('title', 'text', 'image', 'targets'):
        setattr(post, field, data[field])
    post.published_date = timezone.now()
    post.save()
    default_storage.delete(old_image)
    return post, False
```

가정마다 `detected` Post를 한 건으로 유지하기 위해 "있으면 덮어쓰기, 없으면 새로 만들기"로 처리한다. 엣지 계정만 부를 수 있다(4.2).

1. 입구가 시리얼라이저로 `title`, `text`, `image`, `targets`를 검사한다. `targets`는 JSON 문자열에서 dict로 풀린다(1.4). 검사된 값과 엣지 계정·가정을 규칙에 넘긴다.
2. 규칙이 `scope.current_detection(family)`로 엣지 계정의 가정에서 현재 `detected` Post를 찾는다. 계약상 가정마다 많아야 한 건이다.
3. **있으면 덮어쓴다.** `title`, `text`, `image`, `targets`를 새 값으로 바꾸고 `published_date`를 받은 시각으로 바꾼다. `id`, `author`, `family`, `created_date`, `status`는 그대로다. 입구가 200을 돌려준다.
4. **없으면 새로 만든다.** `author`는 토큰의 사용자, `family`는 그 사용자의 가정, `published_date`는 받은 시각, `created_date`는 모델 기본값이고, `status`는 모델 기본값 `detected`가 된다. 입구가 201을 돌려준다.
5. **받은 사진 파일을 그대로 저장한다.** 기존 `perform_create`의 사진 크기 정리(EXIF 회전 보정, 1280px 초과 시 축소, `MAX_FRAME`)는 없앤다(7장 R3). 엣지는 사진을 가로 640px 이하로 줄여 OpenCV로 저장해 올리므로(엣지 설계 3.3절) 1280px를 넘지 않고 EXIF 회전 정보도 없다. 그런데 기존 방식은 회전 보정 단계가 매번 사진 전체를 디코드했다. A2는 구성이 바뀔 때마다 오는 가장 잦은 쓰기 경로라 이 디코드를 없애는 효과가 가장 크다.
6. **`detect_labels` 호출과 `label` 채우기는 삭제한다.** 엣지가 보낸 `targets`를 그대로 저장한다.

**덮어쓸 때 이전 사진 파일은 지운다.** Django는 `ImageField`에 새 파일을 저장해도 이전 파일을 지우지 않는다(`upload_to` 경로에 새 이름으로 저장). 덮어쓰기는 게시물이 쌓이지 않게 하려는 것이므로, 이전 파일도 남기지 않도록 새 사진을 저장한 뒤 이전 파일 이름으로 `default_storage.delete()`를 부른다.

- 지워도 되는 이유: `detected` Post의 사진은 그 Post만 쓴다. 미션이 되는 순간(A7) 그 Post는 `detected`가 아니게 되고, 그 뒤의 A2는 새 Post를 만들기 때문에 미션의 사진은 덮어쓰기 대상이 되지 않는다.
- 엣지는 게시마다 사진을 보내므로(계약 A2) 기본 이미지(`images/default_error.png`)가 덮어쓰기 대상이 되는 일은 없다.
- 앱이 직전에 받은 알림의 `image` URL은 덮어쓴 뒤 열리지 않게 된다. 앱은 알림을 주기적으로 다시 받으므로 새 URL을 받는다.

`title`(`book 2, cup 1` 또는 `empty`)과 `targets`의 내용은 엣지가 계약에 맞춰 보낸다(E-4). 서버는 그대로 저장한다.

### 2.3 A3 `GET /api_root/Post/?status=` (교육자·아이) — `api/posts` → `scope` — S-7, S-13

```python
def get_queryset(self):
    posts = posts_of(family_of(self.request.user))
    status_param = self.request.query_params.get('status')
    return posts.filter(status=status_param) if status_param else posts
```

- 규칙 모듈을 거치지 않는 단순 조회다. 가정 범위와 정렬은 `scope.posts_of()`가 정한다.
- 요청한 계정의 가정에 속한 Post만 나온다. A4의 `get_object()`도 이 쿼리 안에서 찾는다(2.0).
- `published_date` 최신순, 같은 시각이면 `id` 큰 순이다.
- 조건은 `status` 하나이며 생략할 수 있고, 빈 문자열도 생략으로 본다. `django-filter`는 설치돼 있지 않고 조건이 하나뿐이라 직접 거른다.
- 페이지 클래스를 두지 않아 JSON 배열로 나간다. 효과가 없던 `PAGE_SIZE` 설정은 지운다(4.1).
- 응답 항목은 1.4의 전체 필드다.

### 2.4 A4 `GET /api_root/Post/<id>/` (교육자·아이) — `api/posts` → `scope`

- 뷰셋 기본 `retrieve`. 1.4의 전체 필드를 돌려준다.
- 다른 가정의 `<id>`는 404다(2.0).

### 2.5 A5 (없앰) — 수정 요청을 받지 않는 방식 — `api/posts`

계약에서 A5가 없어졌고, 게시물 수정(`PATCH`)·삭제(`DELETE`) API도 폐기됐다(고정된 결정 7, S-11). 서버는 앱이 게시물을 고치거나 지우는 일반 경로를 두지 않는다. 기존 삭제 기능은 A10 미션 취소(2.10)로 바뀌었다.

- `PostViewSet`에 `UpdateModelMixin`·`DestroyModelMixin`을 넣지 않는다(2.0). 라우터는 `/api_root/Post/<id>/`에 `GET`만 연결하므로 `PATCH`·`PUT`·`DELETE`는 DRF가 405로 돌려준다. 별도 차단 코드는 두지 않는다.
- 게시물이 API로 바뀌는 경우는 아래 네 가지뿐이고, 모두 규칙 모듈 안에서만 일어난다.
  - A2: 가정의 `detected` Post의 `title`·`text`·`image`·`targets`·`published_date` 덮어쓰기 (엣지, `services/detections`)
  - A7: `detected` → `todo` (교육자, `services/missions`)
  - A8: `todo` → `done`과 완료 기록 (아이, `services/missions`)
  - A10: `todo` → `detected`, 또는 `detected` Post가 이미 있으면 그 미션 Post 삭제 (교육자, `services/missions`)
- 미션(`todo`·`done`)의 내용은 미션이 된 뒤 바뀌지 않는다. 완료한 미션은 지우지 않고 남긴다(G4). 고치거나 지울 일이 있으면 운영자가 관리자 페이지를 쓴다(5.4).

### 2.6 A6 `GET /api_root/alert/` (교육자) — `api/board` → `services/detections` — S-5

입구 (`api/board.py`):

```python
@api_view(['GET'])
@permission_classes([IsEducator])
def alert(request):
    found = current_alert(family_of(request.user))
    if found is None:
        return Response([])
    post, total = found
    data = PostSerializer(post, context={'request': request}).data
    return Response([{
        'post_id': post.id,
        'targets': post.targets,
        'total': total,
        'image': data['image'],
        'detected_date': data['published_date'],
    }])
```

규칙 (`services/detections.py`):

```python
ALERT_THRESHOLD = 3

def current_alert(family):
    post = current_detection(family)
    if post is None or todo_missions(family).exists():
        return None
    total = sum(post.targets.values())
    return (post, total) if total >= ALERT_THRESHOLD else None
```

1. 규칙이 교육자의 가정에서 현재 `detected` Post를 본다(`scope.current_detection`). 계약상 가정마다 많아야 한 건이고, "지금 그 가정의 카메라에 보이는 구성"이다(고정된 결정 9).
2. 아래 세 조건을 모두 만족하면 `(Post, 합계)`를, 하나라도 어긋나면 `None`을 돌려준다. 입구는 앞의 경우 알림 1건을 담은 배열을, 뒤의 경우 `[]`를 돌려준다.
   - `detected` Post가 있다. 미션을 만든 직후 엣지가 아직 다시 올리지 않았으면 없을 수 있다. 이것은 정상 흐름이므로 `None`을 확인한다.
   - 그 가정에 `todo` 상태 Post가 하나도 없다(`scope.todo_missions`).
   - `targets` 개수 합이 3 이상이다. 종류는 가리지 않고 더한다(고정된 결정 2). 기준 3은 `ALERT_THRESHOLD` 한 곳에 둔다.
3. 입구가 `image`와 `detected_date`를 `PostSerializer` 출력에서 가져와 A3·A4와 같은 URL·시각 형식을 쓴다. `detected_date`는 그 Post의 `published_date`, 즉 마지막으로 덮어쓴 시각이다.

알림 판단을 감지 기록 덮어쓰기(A2)와 같은 규칙 모듈에 두는 이유는 둘 다 "가정의 현재 `detected` Post" 하나를 다루기 때문이다(6.1).

쿼리는 `detected` Post 1건과 `todo` 존재 여부 1건, 두 번이다. 다른 가정의 감지 기록과 미션은 조건에 들어가지 않으므로, 가정 A의 물건이 3개 이상 쌓여도 가정 B의 교육자에게는 알림이 나오지 않는다(요구조건 6장 11번).

같은 Post가 덮어쓰이므로 구성이 바뀌어도 `post_id`는 그대로일 수 있다. 서버는 이를 따로 구분하지 않는다. 앱은 "직전 조회에는 알림이 없었고 이번에는 있다"로 새 알림을 판단한다(계약).

이 규칙에 따른 흐름은 다음과 같다(모두 한 가정 안).

- 미션을 만들면 `detected` Post가 `todo`가 되므로 알림이 사라진다.
- 물건 4개 이상으로 만든 미션을 아이가 하나씩 치우는 동안 엣지가 중간 구성(예: 3개)을 올리면 새 `detected` Post가 생기고 이후로는 그 한 건이 덮어쓰이지만, `todo`가 남아 있어 알림이 다시 뜨지 않는다(요구조건 6장 6번).
- A8로 미션이 `done`이 되면 `todo`가 없어지고, 그 뒤로는 `detected` Post의 합계로 다시 판단한다.

### 2.7 A7 `POST /api_root/mission/` (교육자) — `api/missions` → `services/missions` — S-6

입구 (`api/missions.py`):

```python
@api_view(['POST'])
@permission_classes([IsEducator])
def mission_create(request):
    post = create_mission(family_of(request.user))
    return Response(PostSerializer(post, context={'request': request}).data, status=201)
```

규칙 (`services/missions.py`):

```python
def create_mission(family):
    post = current_detection(family)
    post.status = 'todo'
    post.save()
    return post
```

1. 요청 본문은 읽지 않는다(계약상 내용 없음). 규칙이 교육자의 가정에서 현재 `detected` Post(많아야 한 건)를 찾는다. 알림이 떠 있을 때는 이 Post가 A6이 돌려준 Post와 같다.
2. 새 Post를 만들지 않고 그 Post의 `status`만 `todo`로 바꾼다. 따라서 정리 대상은 교육자가 누른 시점의 최신 구성이고(고정된 결정 3), 사진·`targets`·`published_date`·`author`는 마지막으로 덮어쓴 감지 기록 그대로다.
3. 이제 그 가정에 `detected` Post가 없다. 엣지가 다음에 A2를 보내면 새 `detected` Post가 만들어진다(2.2). 그래서 미션의 사진과 정리 대상은 이후 덮어쓰이지 않는다.
4. 입구가 201과 바뀐 Post를 돌려준다.

### 2.8 A8 `POST /api_root/Post/<id>/complete/` (아이) — `api/missions` → `services/missions` → `detection` — S-8

입구 (`api/missions.py`):

```python
def mission_of(request, pk):
    return get_object_or_404(posts_of(family_of(request.user)), pk=pk)


@api_view(['POST'])
@permission_classes([IsChild])
def mission_complete(request, pk):
    mission = mission_of(request, pk)
    matched, detected = complete_mission(mission, request.user, request.FILES['image'])
    return Response({'matched': matched, 'detected': detected,
                     'targets': mission.targets, 'status': mission.status})
```

규칙 (`services/missions.py`):

```python
def complete_mission(mission, child, photo):
    from ..detection import count_objects   # 첫 A8 때 한 번만 cv2와 모델을 읽는다
    with Image.open(photo) as image:
        counts = count_objects(image)
    detected = {name: counts.get(name, 0) for name in mission.targets}
    matched = all(detected[name] >= count for name, count in mission.targets.items())
    if matched:
        mission.status = 'done'
        mission.completed_date = timezone.now()
        mission.completed_by = child
        mission.save()
    return matched, detected
```

1. 아이 계정만 부를 수 있다(4.2). 입구의 `mission_of()`가 아이의 가정 안에서 `<id>`를 찾으므로 다른 가정의 미션은 404다(2.0). `mission_of()`는 A8과 A10이 함께 쓴다.
2. 입구는 multipart의 `image` 한 장을 꺼내 규칙에 넘긴다. 규칙이 메모리에서 연다. 이 사진은 디스크에 저장하지 않는다.
3. 사진을 그대로 3장의 `count_objects`에 넘겨 종류별 개수를 센다. 회전 보정(`exif_transpose`)은 하지 않는다(7장 R4). 앱은 미리보기 화면을 비트맵으로 가져와 긴 변 640px JPEG로 만들어 보내므로 EXIF 회전 정보가 없고, 크기도 이미 모델 입력에 맞다. 사진 한 장만 보고 이전에 보낸 사진과 합산하지 않는다(고정된 결정 4).
4. **검출 모듈은 `complete_mission()` 안에서 불러온다(7장 P1).** 모듈 맨 위에서 불러오면 `cv2` import(약 0.74초)와 모델 적재(약 0.2초)가 서버 시작과 `migrate`·`createsuperuser` 같은 모든 `manage.py` 명령에서 일어난다. 함수 안에서 불러오면 첫 A8 때 한 번만 일어나고, 파이썬이 모듈을 캐시하므로 두 번째부터는 비용이 없다. 대신 서버를 켠 뒤 첫 A8만 약 1초 늦다. 검출 모델은 모든 가정이 함께 쓴다.
5. `detected`는 `targets`에 있는 종류만 담고, 사진에 없으면 0이다. 계약 예시 `{"book": 2, "cup": 0}`과 같다. `person` 등 대상이 아닌 종류는 응답에도 판정에도 들어가지 않는다.
6. 모든 종류에서 검출 개수 ≥ 목표 개수이면 `matched`가 참이다. 초과는 허용한다(계약의 "이상").
7. `matched`이면 `status='done'`, `completed_date=지금`, `completed_by=토큰 사용자(그 가정의 아이)`로 저장한다. 스탬프는 별도 테이블 없이 이 기록으로 집계된다(2.9). 그래서 "스탬프 지급"은 `completed_by` 기록과 같은 뜻이다.
8. 입구가 200과 판정 결과를 돌려준다. `status`는 저장 후 값이다.

앱은 `todo` 미션의 인증 화면에서만 이 API를 부르고, 일치하면 화면을 닫는다(C-7, C-8). 그 밖의 호출은 고정된 결정 8에 따라 따로 다루지 않는다.

### 2.9 A9 `GET /api_root/summary/` (교육자·아이) — `api/board` → `services/missions` — S-9

입구 (`api/board.py`):

```python
@api_view(['GET'])
@permission_classes([IsMember])
def summary(request):
    return Response({**summary_of(request.user), 'role': profile_of(request.user).role})
```

규칙 (`services/missions.py`):

```python
def summary_of(user):
    stamps = Post.objects.filter(completed_by=user).aggregate(
        total=Sum('reward_points'),
        today=Sum('reward_points', filter=Q(completed_date__date=timezone.localdate())),
    )
    return {
        'todo_count': todo_missions(family_of(user)).count(),
        'today_stamps': stamps['today'] or 0,
        'total_stamps': stamps['total'] or 0,
    }
```

- 스탬프와 남은 미션 수는 모두 미션의 결과이므로 미션 규칙 모듈에 둔다. 역할(`role`)은 서비스 규칙이 아니라 계정 정보라 입구가 `scope.profile_of()`로 붙인다.
- 두 합계를 `aggregate` 한 번으로 구한다(7장 P3). 쿼리는 스탬프 집계 1번과 `todo_count` 1번, 두 번이다.
- `total_stamps`: 요청한 사용자가 완료한 Post의 `reward_points` 합. 완료는 아이만 하므로(A8) 교육자는 0이다.
- `today_stamps`: 그중 `completed_date`가 오늘인 것. `USE_TZ=True`에서 `__date` 조회는 현재 시간대(`TIME_ZONE='Asia/Seoul'`)로 바꿔 날짜를 비교하고, `timezone.localdate()`도 같은 시간대의 오늘이다.
- `todo_count`: 요청한 계정의 가정에서 `todo` 상태인 Post의 수(`scope.todo_missions`). 미션은 그 가정의 아이가 맡는다(요구조건 3.7).
- `role`: 요청한 계정의 역할(`educator` 또는 `child`). 앱이 교육자 화면(알림 조회, "미션 생성"·"미션 취소" 버튼)과 아이 화면("정리 완료 인증" 버튼)을 가르는 값이다. 기존의 `is_staff`를 대신한다.
- 합계 대상이 없으면 `Sum`이 `None`을 돌려주므로 `or 0`으로 0을 낸다.

### 2.10 A10 `POST /api_root/Post/<id>/cancel/` (교육자) — `api/missions` → `services/missions` — S-11

입구 (`api/missions.py`):

```python
@api_view(['POST'])
@permission_classes([IsEducator])
def mission_cancel(request, pk):
    post = cancel_mission(mission_of(request, pk))
    return Response(PostSerializer(post, context={'request': request}).data)
```

규칙 (`services/missions.py`):

```python
def cancel_mission(mission):
    current = current_detection(mission.family)
    if current is None:
        mission.status = 'detected'
        mission.save()
        return mission
    mission.image.delete(save=False)
    mission.delete()
    return current
```

1. 교육자 계정만 부를 수 있다(4.2). 입구의 `mission_of()`가 교육자의 가정 안에서 `<id>`를 찾으므로 다른 가정의 미션은 404다. 요청 본문은 읽지 않는다(계약상 내용 없음).
2. 규칙이 그 가정의 현재 `detected` Post가 있는지 본다(`scope.current_detection`). `mission.family`는 요청한 교육자의 가정과 같다. 어느 쪽이든 그 가정의 `detected` Post가 한 건으로 유지되게 처리한다.
   - **없으면** 미션 Post의 `status`를 `detected`로 되돌린다. 그 Post가 다시 "지금 카메라에 보이는 구성"이 된다. 다음 A2는 이 Post를 덮어쓴다.
   - **있으면** 미션 중에 엣지가 올린 그쪽이 더 최신 구성이므로 미션 Post를 지운다. 덮어쓰기(2.2)와 같은 이유로 그 사진 파일도 `image.delete(save=False)`로 함께 지운다. 미션 Post의 사진은 그 Post만 쓴다.
3. 입구가 200과 남은 `detected` Post를 돌려준다. 첫 경우에는 되돌린 미션 Post, 둘째 경우에는 원래 있던 `detected` Post다. 응답의 `id`가 요청한 `<id>`와 다를 수 있다.
4. `completed_date`·`completed_by`·`reward_points`는 다루지 않는다. `todo` 미션에는 완료 기록이 없으므로 스탬프는 생기지도 줄지도 않는다(2.9의 집계는 `completed_by` 기준).

취소 뒤의 흐름:

- 그 가정에 `todo` Post가 없어지므로 A6의 "진행 중인 미션 없음" 조건이 다시 성립한다. 남은 `detected` Post의 합계가 3 이상이면 알림이 다시 뜬다(요구조건 3.3절 취소 규칙).
- A9의 `todo_count`가 1 줄고 스탬프는 변하지 않는다. 취소한 미션은 `할 일` 목록에서 사라진다.

앱은 `todo` 미션의 상세 화면에서만 이 API를 부른다(C-7). `todo`가 아닌 Post에 대한 호출은 고정된 결정 8에 따라 따로 다루지 않는다.

---

## 3. 완료 판정 알고리즘 (`blog/detection.py`)

검출 코드는 `blog/detection.py`에 둔다. 서버의 객체 인식은 A8에서만 부른다(고정된 결정 6). `detection.py`는 모듈 맨 위에서 `cv2`를 불러오고 모델을 적재한다. 이 모듈을 부르는 곳은 `services/missions.complete_mission()` 하나뿐이고, 그 함수 안에서 불러오므로(2.8의 4번) 적재는 첫 A8 때 한 번 일어난다. 가정·계정·Post를 모르는 순수한 판정 엔진이며, 모델과 판정 방식은 가정과 상관없이 같다.

### 3.1 모델과 기준값

| 항목 | 값 | 이유 |
| :--- | :--- | :--- |
| 모델 | `yolov5/yolov5s.onnx`, `cv2.dnn.readNetFromONNX` | 기존 그대로. 출력은 `(1, 25200, 85)` = `cx, cy, w, h, objectness, 클래스 80개` |
| 클래스명 | `yolov5/coco.names` (80줄) | 계약의 종류명(COCO 영문)과 같은 목록 |
| 입력 크기 | 640 × 640 레터박스 | 기존 `letterbox` 그대로 |
| 신뢰도 기준 `CONF_THRESHOLD` | **0.25** | 엣지 YOLOv5(`conf_thres=0.25`)와 맞춘다. 같은 모델·같은 기준으로 세야 엣지가 센 정리 대상과 서버가 센 개수의 기준이 같다 |
| NMS IoU 기준 `IOU_THRESHOLD` | **0.45** | 엣지 YOLOv5(`iou_thres=0.45`)와 맞춘다 |
| NMS 방식 | 종류별(class-wise) | YOLOv5 기본값(`agnostic=False`)과 같다. 책 위에 놓인 컵처럼 다른 종류가 겹쳐도 둘 다 센다 |

기존 `detect_labels`의 기준값 0.35는 위 값으로 바꾼다.

### 3.2 처리 순서

```python
YOLO_DIR = settings.BASE_DIR / 'yolov5'
yolo_net = cv2.dnn.readNetFromONNX(str(YOLO_DIR / 'yolov5s.onnx'))
YOLO_NAMES = (YOLO_DIR / 'coco.names').read_text().splitlines()
CONF_THRESHOLD = 0.25
IOU_THRESHOLD = 0.45

def letterbox(image, size=640):                       # 옛 views.py에서 그대로 옮긴 코드
    image = image.convert('RGB')
    scale = size / max(image.size)
    image = image.resize((round(image.width * scale), round(image.height * scale)))
    canvas = Image.new('RGB', (size, size), (114, 114, 114))
    canvas.paste(image, ((size - image.width) // 2, (size - image.height) // 2))
    return canvas

def count_objects(image):
    blob = cv2.dnn.blobFromImage(np.array(letterbox(image)), 1 / 255, (640, 640))
    yolo_net.setInput(blob)
    out = yolo_net.forward()[0]                       # (25200, 85)
    out = out[out[:, 4] > CONF_THRESHOLD]             # objectness로 먼저 거른다
    scores = out[:, 5:] * out[:, 4:5]                 # 클래스 신뢰도 = objectness × 클래스 확률
    class_ids = scores.argmax(1)
    confidences = scores.max(1)
    keep = confidences > CONF_THRESHOLD
    out, class_ids, confidences = out[keep], class_ids[keep], confidences[keep]
    boxes = np.column_stack([out[:, 0] - out[:, 2] / 2,   # 좌상단 x
                             out[:, 1] - out[:, 3] / 2,   # 좌상단 y
                             out[:, 2], out[:, 3]])       # w, h
    indices = cv2.dnn.NMSBoxesBatched(boxes.tolist(), confidences.tolist(), class_ids.tolist(),
                                      CONF_THRESHOLD, IOU_THRESHOLD)
    return Counter(YOLO_NAMES[class_ids[i]] for i in np.array(indices).flatten())
```

1. **전처리**: RGB로 바꾸고 긴 변을 640에 맞춰 축소한 뒤 회색(114) 640×640 캔버스 가운데에 놓는다. `blobFromImage`는 `swapRB=False`라 RGB 순서가 유지되고, 이는 YOLOv5 입력 순서와 같다.
2. **추론**: 25200개 후보 박스를 얻는다.
3. **후보 거르기**: 먼저 objectness가 0.25를 넘는 박스만 남긴다(7장 P2). 클래스 신뢰도는 objectness × 클래스 확률이라 objectness보다 클 수 없으므로, 여기서 빠진 박스는 다음 단계에서도 어차피 빠진다. 결과는 같고 계산할 행이 25200개에서 수십 개로 줄어 후처리가 약 7ms에서 0.3ms로 준다. 남은 박스마다 클래스 신뢰도의 최댓값과 그 클래스를 고르고, 0.25를 넘는 것만 남긴다.
4. **겹친 박스 정리(NMS)**: 중심 좌표를 좌상단 좌표로 바꾸고, 종류별로 IoU 0.45를 넘게 겹친 박스 중 신뢰도가 가장 높은 것만 남긴다. 좌표는 레터박스 640 공간 그대로 쓴다. 개수만 필요하므로 원본 좌표로 되돌리지 않는다.
5. **개수 세기**: 남은 박스의 클래스명을 `Counter`로 센다. 결과는 `{'book': 2, 'cup': 1, 'person': 1}`처럼 사진에 있는 모든 종류를 담고, `complete_mission()`이 `targets`의 종류만 골라 쓴다(2.8).

### 3.3 확인한 사항

설계 중 현재 venv(OpenCV 5.0.0)로 확인했다.

- `cv2.dnn.NMSBoxesBatched`가 있다.
- ONNX 출력 형태가 `(1, 25200, 85)`이다.
- `media/images`의 기존 사진으로 위 순서를 돌리면, NMS 전에는 개 1마리가 박스 6개(`dog: 6`)로 잡히고 NMS 후에는 `dog: 1`이 된다. 기존 `detect_labels`가 개수를 셀 수 없던 이유이고, NMS가 필요한 이유다.
- 아무것도 없는 사진에서는 빈 `Counter`가 나온다(`NMSBoxesBatched`가 빈 결과를 돌려줌).

---

## 4. 인증과 권한

### 4.1 인증 — S-1

```python
# mysite/settings.py
REST_FRAMEWORK = {
    'DEFAULT_AUTHENTICATION_CLASSES': [
        'rest_framework.authentication.TokenAuthentication',
    ],
    'DEFAULT_PERMISSION_CLASSES': [
        'rest_framework.permissions.IsAuthenticated',
    ],
    'DEFAULT_RENDERER_CLASSES': [
        'rest_framework.renderers.JSONRenderer',
    ],
}
```

- 인증 클래스는 `TokenAuthentication` 하나만 둔다. `SessionAuthentication`을 넣으면 관리자 페이지에 로그인한 브라우저가 토큰 없이 API를 부를 수 있어 S-1("유효한 토큰이 있어야 응답")과 어긋난다. 운영자의 관리자 로그인 세션(5.1, 5.4)은 API에 영향을 주지 않는다.
- 웹용 로그인 설정(`LOGIN_URL` 등)은 두지 않는다. 서버 관리 화면은 관리자 페이지의 로그인을 그대로 쓴다(5.1).
- 기본 권한을 `IsAuthenticated`로 둔다. 각 API에는 4.2의 역할 권한이 더해진다. 토큰이 없거나 틀리면 DRF가 401을 돌려준다.
- A1(`obtain_auth_token`)은 뷰 자체가 인증·권한을 비워 두어 예외다(2.1).
- `PAGE_SIZE`는 지운다. 페이지 클래스가 없어 효과가 없었고, 계약은 배열 응답이다.
- 응답 형식은 `JSONRenderer` 하나만 둔다(7장 R9). DRF 기본값에 들어 있는 브라우저용 화면(`BrowsableAPIRenderer`)은 토큰 인증만 받는 이 서버에서는 브라우저로 쓸 수 없다(항상 401). 엣지·앱이 받는 JSON은 그대로다.
- 토큰 인증은 CSRF 검사를 하지 않으므로 엣지·앱의 POST에 CSRF 토큰이 필요 없다.

### 4.2 역할 권한 (`blog/api/permissions.py`) — S-1

```python
from rest_framework.permissions import BasePermission
from ..scope import profile_of


class RolePermission(BasePermission):
    roles = ()

    def has_permission(self, request, view):
        profile = profile_of(request.user)
        return profile is not None and profile.role in self.roles


class IsEdge(RolePermission):
    roles = ('edge',)


class IsEducator(RolePermission):
    roles = ('educator',)


class IsChild(RolePermission):
    roles = ('child',)


class IsMember(RolePermission):          # 교육자와 아이
    roles = ('educator', 'child')
```

- 계정의 `Profile.role`이 허용 목록에 있으면 통과한다. 계정에서 `Profile`을 꺼내는 일은 `scope.profile_of()` 한 곳에서 하고, A9의 `role`도 같은 함수로 구한다. 교육자 구분에 쓰던 DRF `IsAdminUser`(`is_staff` 검사)는 쓰지 않는다.
- `Profile`이 없는 계정(운영자, 가정에 넣지 않은 계정)은 `profile_of()`가 `None`을 돌려줘 모든 API에서 403이다. 운영자는 서버 관리 화면과 관리자 페이지만 쓴다.
- 토큰 없는 요청도 이 검사에서 걸리지만, DRF는 인증되지 않은 요청의 권한 실패를 401로 돌려준다. 따라서 "토큰 없음 401, 역할이 다름 403"으로 나뉜다.
- 적용 위치(입구마다 하나씩):

| 입구 | API | 권한 |
| :--- | :--- | :--- |
| `api/posts.PostViewSet` | A2 (`create`) | `IsEdge` (`get_permissions()`가 고름) |
| `api/posts.PostViewSet` | A3·A4 (`list`·`retrieve`), 계약에 없는 `PATCH` 등 | `IsMember`. `PATCH` 등은 검사를 통과한 뒤 405 |
| `api/board.alert` | A6 | `@permission_classes([IsEducator])` |
| `api/board.summary` | A9 | `@permission_classes([IsMember])` |
| `api/missions.mission_create` | A7 | `@permission_classes([IsEducator])` |
| `api/missions.mission_complete` | A8 | `@permission_classes([IsChild])` |
| `api/missions.mission_cancel` | A10 | `@permission_classes([IsEducator])` |

### 4.3 가정 범위 (`blog/scope.py`) — S-13

- 역할 권한을 통과한 요청만 뷰에 들어오므로, 뷰 안에서 `family_of(request.user)`는 항상 가정을 돌려준다.
- 모든 Post 쿼리는 `scope`의 `posts_of`·`current_detection`·`todo_missions`로 가정을 건다(2.0). 다른 가정의 Post 번호로 A4·A8·A10을 부르면 가정 안에서 찾지 못해 404다. 403이 아니라 404인 것은 다른 가정의 게시물이 있다는 사실도 알리지 않기 위해서다(계약).
- 스탬프 집계(A9)는 `completed_by=요청 계정`이라 원래 계정 단위다. 계정이 한 가정에만 속하므로 가정 범위와 같다.

### 4.4 역할별 사용 범위

| 역할 | 쓰는 API | 그 밖의 API |
| :--- | :--- | :--- |
| 엣지 (`edge`) | A1, A2 | 403 |
| 아이 (`child`) | A1, A3, A4, A8, A9 | 403 |
| 교육자 (`educator`) | A1, A3, A4, A6, A7, A9, A10 | 403 |
| 운영자 (`superuser`, 가정 없음) | A1만 가능(쓰지 않음). 서버 관리 화면과 관리자 페이지 사용 | 403 |

### 4.5 API가 아닌 경로

- 서버 관리 화면(`/`, `/post/<id>/`, 화면 구성은 나중에 정함)과 관리자 페이지(`/admin/`)는 Django 뷰라 토큰 대신 관리자 로그인 세션을 쓴다. 둘 다 `is_staff` 계정만 들어간다. 가정 계정은 `is_staff`를 켜지 않으므로 운영자만 쓴다(5.1, 5.4).
- 업로드 사진(`/media/...`)은 지금처럼 `static()`으로 공개 제공한다. 앱이 `image` URL로 사진을 바로 받을 수 있어야 하기 때문이다. 사진 주소 인증은 범위 밖이다(계약).

### 4.6 개발·배포 설정 (`mysite/settings.py`, `manage.py`)

- `SECRET_KEY`와 `DEBUG`는 코드에 두지 않고 환경변수로 읽는다.
  - `DJANGO_DEBUG`: `1`일 때만 `DEBUG = True`. `manage.py`가 기본값 `1`을 넣으므로 `runserver`·`test`는 그대로 개발 모드다. 배포 WSGI에는 기본값이 없어 `DEBUG`가 꺼진다.
  - `DJANGO_SECRET_KEY`: 배포(`DEBUG` 꺼짐)에서 없으면 `ImproperlyConfigured`로 시작하지 않는다. 개발 모드에서 없으면 개발 전용 고정 키를 쓴다.
- `DEBUG`가 꺼지면 `SESSION_COOKIE_SECURE`, `CSRF_COOKIE_SECURE`를 켠다. HTTPS 강제는 PythonAnywhere의 Force HTTPS로 한다.
- `DEBUG`가 꺼지면 `static()`이 `/static/`·`/media/`를 내주지 않는다. 배포 서버에서 `collectstatic`을 하고 웹 서버의 정적 파일 경로(`/static/` → `staticfiles`, `/media/` → `media`)를 따로 연결한다.
- 예전 코드에 박혀 있던 키는 git 기록에 남아 있으므로 쓰지 않는다. 배포 서버에는 새로 만든 키를 넣는다.

---

## 5. 서버 관리 화면과 관리자 페이지 — S-10

기존 웹 블로그는 **운영자 전용 서버 관리 화면**으로 바뀌었다(S-10, 8.1). 운영자가 모든 가정을 다루고, 교육자·아이·엣지 계정은 웹을 쓰지 않는다. 교육자는 결과를 앱에서만 확인한다. **화면 구성은 나중에 정한다.** 이 장은 그때까지 정해 둘 것(누가 어떻게 들어오는지, 무엇을 없애는지, 다른 모듈과의 관계)과, 구성이 정해지기 전까지 남겨 두는 최소 화면만 다룬다.

### 5.1 들어오는 사람과 방식 (`blog/web.py`)

| 항목 | 정한 것 |
| :--- | :--- |
| 쓰는 사람 | 운영자(`is_staff`)만. 가정 계정(교육자·아이·엣지)은 `is_staff`가 꺼져 있어 들어오지 못한다(1.1) |
| 로그인 | 따로 두지 않는다. Django 기본 `staff_member_required`를 화면마다 붙여, 로그인 안 한 상태로 열면 관리자 페이지 로그인 화면(`/admin/login/`)으로 보낸다. 로그인한 뒤에는 원래 화면으로 돌아온다(`next`) |
| 로그아웃 | 관리자 페이지의 로그아웃(`admin:logout`)을 쓴다. 이 Django 버전에서는 POST만 받으므로 `base.html`에 작은 POST 폼 버튼으로 둔다 |
| 범위 | 모든 가정. 가정 범위(`scope`)를 걸지 않는다. 관리자 페이지(5.4)와 같다 |
| 하는 일 | 읽기만 한다. 기록을 고치거나 지우는 일은 관리자 페이지(5.4)에서 한다. 서버 관리 화면에 상태를 바꾸는 경로를 둘지는 화면 구성을 정할 때 함께 정한다 |

없애는 것: 교육자 로그인용으로 설계했던 `educator_required`, `login/`·`logout/` 경로, `login.html`, `LOGIN_URL`·`LOGIN_REDIRECT_URL`·`LOGOUT_REDIRECT_URL` 설정. 모두 아직 코드에 없는 설계였으므로 6.3의 파일 목록에서 빠진다.

```python
# blog/web.py
@staff_member_required
def post_list(request):
    posts = Post.objects.select_related('family', 'author').order_by(*Post.NEWEST_FIRST)
    return render(request, 'blog/post_list.html', {'posts': posts})


@staff_member_required
def post_detail(request, pk):
    post = get_object_or_404(Post, pk=pk)
    return render(request, 'blog/post_detail.html', {'post': post})
```

- 위 두 화면은 **화면 구성이 정해지기 전까지의 최소 화면**이다. 기존 웹 블로그의 목록·상세를 운영자가 모든 가정에 대해 보도록 바꾼 것이다. 구성이 정해지면 이 절과 5.2를 다시 쓴다.
- 운영자는 가정 범위 밖에 있으므로 `scope.posts_of(family)`를 쓰지 않고 모델을 직접 조회한다. 관리자 페이지와 같은 처지다. 목록 순서는 API 목록(A3)과 같은 최신순이고, 그 정렬 기준은 `Post.NEWEST_FIRST` 한 곳에 둔다(1.2).
- 가정이 없는 옛 게시물(1.3의 3번)도 이 목록에 보인다. 운영자가 확인해 관리자 페이지에서 지운다.
- 관리자 로그인 세션은 API 인증에 쓰이지 않는다(4.1). 운영자가 로그인해도 API는 여전히 토큰을 요구한다.
- `base.html` 머리에는 로그인한 운영자 이름, "관리자 페이지" 링크, 로그아웃 버튼만 둔다. 예전의 작성(+) 링크는 없앤다(5.3).

### 5.2 최소 화면의 표시 항목 (`post_list.html`, `post_detail.html`)

목록의 게시물 한 건:

```html
<div class="post">
    <div class="date">{{ post.published_date }}</div>
    <span class="label status-{{ post.status }}">{{ post.get_status_display }}</span>
    <span class="family">{{ post.family|default:"가정 없음" }}</span>
    <span class="author">게시 계정 {{ post.author.username }}</span>
    <h1><a href="{% url 'post_detail' pk=post.pk %}">{{ post.title }}</a></h1>
    <p class="targets">정리 대상: {{ post.targets_text|default:"없음" }}</p>
    <img src="{{ post.image.url }}" class="rounded intruder-image-list" alt="{{ post.title }}">
</div>
```

- **상태**: 한국어 표시명(감지 / 정리 필요 / 정리 완료)을 Bootstrap 3의 `label` CSS 클래스(모델 필드가 아님) 배지로 보인다. 색은 `blog.css`에 `status-detected`(회색), `status-todo`(주황), `status-done`(초록) 세 규칙을 추가한다.
- **게시 계정**: 게시물을 올린 계정의 아이디를 가정 이름 옆에 보인다. 어느 계정이 올린 게시물인지 확인하기 위한 것이다.
- **가정**: 모든 가정의 기록이 섞여 나오므로 가정 이름을 함께 보인다. 가정이 없는 게시물은 "가정 없음"이다.
- **정리 대상**: `targets_text()`로 `book 2, cup 1`처럼 보이고, 비어 있으면 "없음"이다.
- 상세 화면(`post_detail.html`)은 지금의 제목·본문·게시일 표시를 그대로 두고 수정(연필) 링크만 없앤다(5.3).

### 5.3 없애는 웹 기능 (글 작성·수정)

기존 웹 블로그의 글 작성·수정 기능과 서비스와 관계없는 페이지를 아래와 같이 없앤다. 화면 구성과 상관없이 정해진 것이다(계약의 폐기 항목).

| 대상 | 처리 |
| :--- | :--- |
| `views.post_new`, `views.post_edit` | 함수 삭제(`views.py` 자체가 `web.py`·`api/`로 나뉘며 없어진다) |
| `urls.py`의 `post/new/`, `post/<int:pk>/edit/` | 경로 삭제 |
| `blog/forms.py` (`PostForm`) | 파일 삭제. 다른 곳에서 쓰지 않는다 |
| `templates/blog/post_edit.html` | 파일 삭제 |
| `base.html`의 `{% if user.is_authenticated %}` 작성(+) 링크 | 삭제하고 운영자 이름·관리자 페이지 링크·로그아웃 버튼으로 바꾼다(5.1) |
| `post_detail.html`의 `{% if user.is_authenticated %}` 수정(연필) 링크 | 블록 삭제. 제목·본문·게시일 표시는 그대로 둔다 |
| `blog.css`의 `.save`, `.top-menu` 규칙 | 삭제. 각각 저장 버튼과 작성(+) 링크에만 쓰였다(7장 R6) |
| `views.js_test`, `js_test/` 경로, `templates/blog/js_test.html` | 삭제. 숫자 맞추기 연습 페이지로 서비스와 관계없다(7장 R2) |

- 위 링크는 `{% url 'post_new' %}`·`{% url 'post_edit' %}`를 쓰므로 경로를 지우면서 함께 지워야 템플릿 렌더링이 깨지지 않는다.
- 이로써 게시물을 만들거나 덮어쓰는 경로는 엣지의 A2 하나뿐이다. "`detected` Post는 가정마다 많아야 한 건" 규칙을 웹에서 깰 일이 없다.
- 기록을 직접 고치거나 지울 일은 운영자가 관리자 페이지에서 한다(5.4).
- 서버 관리 화면에 남는 화면은 화면 구성이 정해지기 전까지 목록(`/`)과 상세(`/post/<id>/`) 둘이다.

### 5.4 관리자 페이지 (`blog/admin.py`) — S-10, S-12

관리자 페이지는 운영자 전용이다. Django 관리자 페이지는 `is_staff` 계정만 들어오고, 운영자 계정은 `python manage.py createsuperuser`로 만들어 `is_staff`와 `superuser`가 함께 켜진다(계약). 관리자 페이지는 Django 기본 화면으로 모델을 직접 다루므로 규칙 모듈과 `scope`를 쓰지 않는다. 운영자는 모든 가정을 본다.

```python
class ProfileInline(admin.TabularInline):
    model = Profile
    fields = ('user', 'role')
    extra = 3
    max_num = 3


@admin.register(Family)
class FamilyAdmin(admin.ModelAdmin):
    list_display = ('id', 'name')
    inlines = [ProfileInline]


admin.site.unregister(User)

@admin.register(User)
class MemberUserAdmin(UserAdmin):
    list_display = ('username', 'family', 'role', 'is_staff')

    @admin.display(description='가정')
    def family(self, user):
        return user.profile.family if hasattr(user, 'profile') else '-'

    @admin.display(description='역할')
    def role(self, user):
        return user.profile.get_role_display() if hasattr(user, 'profile') else '-'


@admin.register(Post)
class PostAdmin(admin.ModelAdmin):
    list_display = ('id', 'family', 'title', 'status', 'targets_text', 'reward_points',
                    'published_date', 'completed_date', 'completed_by')
    list_filter = ('family', 'status')
    search_fields = ('title',)
```

**가정 하나와 계정 세 개를 만드는 순서 (S-12)**

1. **사용자 추가**를 세 번 한다(교육자·아이·엣지 계정). Django 기본 화면에서 아이디와 비밀번호를 넣는다. 스태프 권한(`is_staff`)과 최상위 사용자 권한은 기본값대로 꺼 둔다.
2. **가정 추가**를 연다. 가정 이름을 넣고, 아래 인라인 세 줄에 1번의 계정과 역할(교육자·아이·엣지)을 하나씩 고른 뒤 저장한다.
3. 엣지 PC와 앱은 각 계정으로 A1을 불러 토큰을 받는다. 운영자가 토큰을 따로 나눠 줄 필요는 없다.

- 인라인은 최대 세 줄이고, `(family, role)` 유일 제약 때문에 한 가정에 같은 역할을 두 번 넣으면 저장되지 않는다. 한 계정은 `OneToOneField`라 두 가정에 들어가지 않는다.
- 사용자 목록에는 가정과 역할을 열로 보인다. 가정이 없는 계정(운영자, 아직 가정에 넣지 않은 계정)은 `-`로 보인다.
- 게시물 목록에는 가정·상태·정리 대상을 열로 보이고, 가정과 상태로 거를 수 있다. 운영자는 모든 가정의 기록을 본다(요구조건 1.2).
- 게시물 수정 화면에서 `targets`, `status`, `reward_points` 등을 직접 고치거나 기록을 지울 수 있다. 서버 관리 화면과 API에는 수정·삭제가 없으므로 이곳이 기록을 고치는 유일한 경로다(서버 관리 화면의 구성을 정할 때 바뀔 수 있다, 5.1).
- 1.3의 3번처럼 가정이 없는 옛 게시물은 가정 필터의 "없음"으로 골라 지운다.

---

## 6. 모듈 구성과 변경할 파일

### 6.1 모듈 구성

`blog` 앱 하나 안을 네 층으로 나눈다. **입구**는 들어오는 쪽(앱·엣지의 REST, 운영자의 서버 관리 화면과 관리자 페이지)별로, **규칙**은 다루는 대상(감지 기록, 미션)별로 묶는다.

```text
blog/
├── urls.py                웹 경로 + api_root/ → api/urls.py
│
├── api/                   [입구] REST API (엣지·앱)
│   ├── urls.py            API 경로 (A2 ~ A10)
│   ├── posts.py           게시물: A2 게시, A3 목록, A4 상세
│   ├── board.py           미션 보드 조회: A6 알림, A9 요약
│   ├── missions.py        미션 생명주기: A7 생성, A8 완료, A10 취소
│   ├── serializers.py     [API 공통] Post ↔ JSON
│   └── permissions.py     [API 공통] 역할 검사
├── web.py                 [입구] 서버 관리 화면 (운영자, 구성은 나중에 정함)
├── admin.py               [입구] 관리자 페이지 (운영자)
│
├── services/              [규칙] 가정 단위 서비스 규칙
│   ├── detections.py      감지 기록: 덮어쓰기(A2), 알림 판단(A6)
│   └── missions.py        미션: 생성(A7), 완료(A8), 취소(A10), 남은 미션 수·스탬프(A9)
├── detection.py           [규칙] 판정 엔진: 사진 한 장의 종류별 개수
│
├── scope.py               [공통] 계정 → 가정·역할, 가정 범위 조회
└── models.py              [데이터] Family, Profile, Post
```

| 층 | 모듈 | 맡는 API·기능 | 들어가는 클래스·함수 | 의존하는 모듈 |
| :--- | :--- | :--- | :--- | :--- |
| 경로 | `blog/urls.py` | 서버 관리 화면 경로, API 경로 연결 | `urlpatterns` | `web`, `api/urls` |
| 경로 | `api/urls.py` | A2 ~ A10 경로 | `router`(`SimpleRouter`), `urlpatterns` | `api/posts`, `api/board`, `api/missions` |
| 입구 | `api/posts.py` | **게시물** — A2 감지 기록 게시, A3 목록, A4 상세 (A5 없음 → 405) | `PostViewSet`(`get_permissions`, `get_queryset`, `create`) | `services/detections`, `scope`, `api/serializers`, `api/permissions` |
| 입구 | `api/board.py` | **미션 보드 조회** — A6 알림, A9 요약 | `alert`, `summary` | `services/detections`, `services/missions`, `scope`, `api/serializers`, `api/permissions` |
| 입구 | `api/missions.py` | **미션 생명주기** — A7 생성, A8 완료, A10 취소 | `mission_create`, `mission_complete`, `mission_cancel`, `mission_of` | `services/missions`, `scope`, `api/serializers`, `api/permissions` |
| API 공통 | `api/serializers.py` | Post ↔ JSON, A2 입력 검사 | `PostSerializer` | `models` |
| API 공통 | `api/permissions.py` | 역할 검사 (S-1) | `RolePermission`, `IsEdge`, `IsEducator`, `IsChild`, `IsMember` | `scope` |
| 입구 | `web.py` | 서버 관리 화면: 운영자 전용, 모든 가정. 구성은 나중에 정하고 그때까지 목록·상세만 (로그인은 관리자 페이지 것을 씀) | `post_list`, `post_detail` (`staff_member_required`) | `models` |
| 입구 | `admin.py` | 관리자 페이지: 가정·계정 만들기, 모든 기록 관리 | `ProfileInline`, `FamilyAdmin`, `MemberUserAdmin`, `PostAdmin` | `models` |
| 규칙 | `services/detections.py` | **감지 기록** — 가정의 `detected` Post 덮어쓰기(A2), 알림 판단(A6) | `save_detection`, `current_alert`, `ALERT_THRESHOLD` | `scope`, `models` |
| 규칙 | `services/missions.py` | **미션** — 생성(A7), 완료 판정(A8), 취소(A10), 남은 미션 수·스탬프(A9) | `create_mission`, `complete_mission`, `cancel_mission`, `summary_of` | `scope`, `models`, `detection`(A8 때만) |
| 규칙 | `detection.py` | 판정 엔진: 사진의 종류별 개수 (S-8) | `count_objects`, `letterbox`, `CONF_THRESHOLD`, `IOU_THRESHOLD` | `yolov5/` 파일, OpenCV |
| 공통 | `scope.py` | 가정 범위 (S-13), 계정의 가정·역할, 여러 규칙이 함께 찾는 조회 | `profile_of`, `family_of`, `posts_of`, `current_detection`, `todo_missions` | `models` |
| 데이터 | `models.py` | 가정·역할·게시물 | `Family`, `Profile`, `Post` | Django ORM |

**묶는 기준**

| 묶음 | 기준 |
| :--- | :--- |
| 입구 `api/posts` (A2·A3·A4) | `/api_root/Post/`라는 같은 경로를 쓴다. A2(`POST`)와 A3(`GET`)은 URL이 같아 한 뷰에 있어야 한다. 대신 A2의 규칙은 `services/detections`에 둔다 |
| 입구 `api/board` (A6·A9) | 앱의 미션 보드가 주기적으로 읽는 상태(알림 카드, 요약 배너)다. 둘 다 읽기만 하고, 요청 내용 없이 계정과 가정만으로 답한다 |
| 입구 `api/missions` (A7·A8·A10) | 미션 한 건의 생명주기(생성 → 완료 또는 취소)다. A8·A10은 같은 방식(`mission_of`)으로 가정 안의 미션을 고른다 |
| 규칙 `services/detections` (A2·A6) | 둘 다 "가정의 현재 `detected` Post" 한 건을 다룬다. 덮어쓰기 규칙과 알림 기준(합계 3)이 감지 기록에 대한 규칙이다 |
| 규칙 `services/missions` (A7·A8·A10·A9) | 미션 상태 전환(`detected`→`todo`→`done`, 취소)과 그 결과(남은 미션 수, 완료로 생긴 스탬프)다. 스탬프는 `completed_by` 기록 그 자체라 별도 모듈로 떼지 않는다 |

기획 세션의 묶음(감지 기록, 게시물 조회, 알림, 미션 생명주기, 요약·스탬프, 인증)과 비교하면 아래가 다르다.

- **감지 기록(A2)과 게시물 조회(A3·A4)는 입구에서는 한 모듈(`api/posts`)이다.** 같은 URL을 쓰기 때문이다. 규칙에서는 A2만 `services/detections`로 가고, A3·A4는 규칙 없이 `scope`의 조회만 쓴다.
- **알림(A6)은 입구에서는 요약(A9)과 함께 `api/board`, 규칙에서는 감지 기록과 함께 `services/detections`다.** 알림 판단은 감지 기록 한 건에 대한 규칙이고, 입구는 앱이 함께 주기적으로 읽는 화면 상태라서다.
- **요약·스탬프(A9)의 규칙은 `services/missions`에 둔다.** 스탬프와 남은 미션 수 모두 미션에서 나온 값이고, 함수 하나짜리 모듈을 만들지 않기 위해서다.
- **인증(A1)은 서버 코드가 없다.** DRF의 `obtain_auth_token`을 `mysite/urls.py`에서 그대로 쓴다.

### 6.2 모듈 간 관계

```mermaid
flowchart TB
    subgraph ROUTE["경로"]
        URLS["blog/urls.py"]
        API_URLS["api/urls.py"]
    end

    subgraph ENTRY["입구"]
        POSTS["api/posts.py<br/>A2 · A3 · A4"]
        BOARD["api/board.py<br/>A6 · A9"]
        MISSIONS_API["api/missions.py<br/>A7 · A8 · A10"]
        WEB["web.py<br/>서버 관리 화면"]
        ADMIN["admin.py<br/>관리자 페이지"]
    end

    subgraph API_COMMON["API 공통"]
        SER["api/serializers.py"]
        PERM["api/permissions.py"]
    end

    subgraph RULE["규칙"]
        DETECTIONS["services/detections.py<br/>덮어쓰기 · 알림 판단"]
        MISSIONS["services/missions.py<br/>생성 · 완료 · 취소 · 요약"]
        DET["detection.py<br/>판정 엔진"]
    end

    subgraph COMMON["공통"]
        SCOPE["scope.py<br/>가정 · 역할 · 가정 범위 조회"]
    end

    MODELS[("models.py<br/>Family · Profile · Post")]

    URLS --> API_URLS
    URLS --> WEB
    API_URLS --> POSTS
    API_URLS --> BOARD
    API_URLS --> MISSIONS_API

    POSTS --> DETECTIONS
    BOARD --> DETECTIONS
    BOARD --> MISSIONS
    MISSIONS_API --> MISSIONS

    POSTS --> SER
    BOARD --> SER
    MISSIONS_API --> SER
    POSTS --> PERM
    BOARD --> PERM
    MISSIONS_API --> PERM

    POSTS --> SCOPE
    BOARD --> SCOPE
    MISSIONS_API --> SCOPE
    PERM --> SCOPE

    DETECTIONS --> SCOPE
    MISSIONS --> SCOPE
    MISSIONS -.->|"A8 때만"| DET

    DETECTIONS --> MODELS
    MISSIONS --> MODELS
    SCOPE --> MODELS
    SER --> MODELS
    WEB --> MODELS
    ADMIN --> MODELS
```

**의존 규칙**

1. 화살표는 한 방향이다. 경로 → 입구 → 규칙 → 공통 → 데이터. 아래 층은 위 층을 부르지 않는다.
2. **규칙 모듈끼리는 서로 부르지 않는다.** `services/detections`와 `services/missions`가 함께 쓰는 조회(가정의 현재 `detected` Post, 진행 중인 미션)는 `scope`에 두고 각자 부른다. 그래서 A6의 "진행 중인 미션이 없으면" 조건과 A9의 `todo_count`가 같은 `todo_missions()`를 쓰고, A2·A6·A7·A10의 "현재 `detected` Post"가 같은 `current_detection()`을 쓴다.
3. **규칙 모듈은 DRF를 모른다.** 요청·응답·시리얼라이저·상태 코드는 입구에만 있다. 규칙은 가정·계정·Post·검사된 값을 받아 Post나 값을 돌려준다. 같은 규칙을 다른 입구(예: 관리 명령)에서 불러도 그대로 쓸 수 있다.
4. **상태를 바꾸는 일은 규칙 모듈에서만 한다.** 입구는 Post를 직접 저장하지 않는다(2.5의 네 경우).
5. **시리얼라이저와 역할 검사는 API 입구만 쓴다.** 그래서 `api/` 안에 둔다. 웹·관리자는 쓰지 않는다.
6. **운영자의 입구(`web`, `admin`)는 `models`를 바로 쓴다.** 운영자는 모든 가정을 다루므로 가정 범위(`scope`)를 걸지 않는다. 상태를 바꾸지 않으므로 규칙 모듈도 부르지 않는다. 서버 관리 화면의 구성을 정할 때 알림 여부나 스탬프 같은 판단을 보여 주게 되면, 같은 규칙을 다시 만들지 않고 `services`의 읽기 함수(`current_alert`, `summary_of`)를 부른다.
7. **`detection.py`는 `services/missions.complete_mission()`만 부른다.** 함수 안에서 불러오므로 다른 모듈을 불러올 때 OpenCV와 모델이 함께 적재되지 않는다(7장 P1).
8. 같은 규칙을 두 곳에 구현하지 않는다. 각 규칙의 자리는 아래와 같다.

| 규칙·조회 | 한 곳 |
| :--- | :--- |
| 목록 정렬(최신순) | `models.Post.NEWEST_FIRST` (API 목록과 서버 관리 화면 목록이 함께 씀) |
| 가정 범위 | `scope.posts_of` (API A3·A4·A8·A10) |
| 가정의 현재 `detected` Post | `scope.current_detection` (A2·A6·A7·A10) |
| 진행 중인 미션 | `scope.todo_missions` (A6 알림 억제, A9 `todo_count`) |
| 계정의 역할 | `scope.profile_of` (API 역할 검사, A9 `role`) |
| 덮어쓰기와 이전 사진 삭제 | `services/detections.save_detection` |
| 알림 기준(합계 3) | `services/detections.ALERT_THRESHOLD` |
| 완료 규칙(모든 종류 ≥ 목표) | `services/missions.complete_mission` |
| 취소 규칙(되돌리기 또는 삭제) | `services/missions.cancel_mission` |
| 스탬프 집계 | `services/missions.summary_of` |
| 검출 기준값(0.25 / 0.45) | `detection.py` |

**API별 호출 경로**

| API | 경로 | 입구 | 규칙 | 공통 |
| :--- | :--- | :--- | :--- | :--- |
| A1 | `POST /api-token-auth/` | DRF `obtain_auth_token` (`mysite/urls.py`) | — | — |
| A2 | `POST /api_root/Post/` | `api/posts.PostViewSet.create` | `services/detections.save_detection` | `scope.family_of`, `current_detection` |
| A3 | `GET /api_root/Post/?status=` | `api/posts.PostViewSet.list` | — | `scope.posts_of` |
| A4 | `GET /api_root/Post/<id>/` | `api/posts.PostViewSet.retrieve` | — | `scope.posts_of` |
| A6 | `GET /api_root/alert/` | `api/board.alert` | `services/detections.current_alert` | `scope.current_detection`, `todo_missions` |
| A7 | `POST /api_root/mission/` | `api/missions.mission_create` | `services/missions.create_mission` | `scope.current_detection` |
| A8 | `POST /api_root/Post/<id>/complete/` | `api/missions.mission_complete` | `services/missions.complete_mission` → `detection.count_objects` | `scope.posts_of` |
| A9 | `GET /api_root/summary/` | `api/board.summary` | `services/missions.summary_of` | `scope.todo_missions`, `profile_of` |
| A10 | `POST /api_root/Post/<id>/cancel/` | `api/missions.mission_cancel` | `services/missions.cancel_mission` | `scope.posts_of`, `current_detection` |

**나누지 않은 것**

| 대상 | 나누지 않는 이유 |
| :--- | :--- |
| API마다 파일 하나(A6 파일, A9 파일 …) | 함수 하나짜리 파일이 된다. 관련 기능을 한곳에 모으려는 목적과 반대다 |
| 스탬프·요약 규칙을 따로 떼기 | 함수 하나(`summary_of`)뿐이고, 스탬프는 미션 완료 기록에서 나온다 |
| `models.py`를 `Family`·`Profile`·`Post`별로 나누기 | 세 모델이 서로 외래 키로 이어져 있고 합쳐서 수십 줄이다 |
| 저장소(repository) 층을 따로 두기 | Django ORM이 그 역할을 한다. 여러 규칙이 함께 쓰는 조회만 `scope`에 모았다 |
| 서버 관리 화면·관리자를 패키지로 만들기 | 지금은 각각 한 파일로 충분하다. 서버 관리 화면은 구성이 정해지기 전까지 화면 둘(목록·상세), 관리자는 등록 넷이다. 구성이 정해져 화면이 늘면 그때 다시 본다 |
| 앱(`blog`)을 여러 Django 앱으로 나누기 | 마이그레이션 이력(0001~0004)이 `blog` 앱에 있고, 모델이 셋뿐이다 |

### 6.3 변경할 파일 목록

모두 `Service_System/` 안이다.

| 파일 | 변경 | 내용 | 관련 |
| :--- | :--- | :--- | :--- |
| `blog/models.py` | 수정 | `Family`·`Profile` 추가, `Post`에 `family`와 필드 5개 추가, `label`·`publish()` 삭제, `STATUS_CHOICES`, `targets_text()` | S-3, S-4, S-12, S-13, R5 |
| `blog/migrations/0005_*.py` | 신규 | `makemigrations` 결과 그대로(`CreateModel` 2개, `AddField` 6개, `label` `RemoveField`) | S-3, S-12, S-13 |
| `blog/scope.py` | 신규 | `profile_of`, `family_of`, `posts_of`, `current_detection`, `todo_missions` | S-13 |
| `blog/services/__init__.py` | 신규 | 빈 파일 | — |
| `blog/services/detections.py` | 신규 | `save_detection`(가정별 덮어쓰기·이전 사진 삭제), `current_alert`, `ALERT_THRESHOLD` | S-4, S-5 |
| `blog/services/missions.py` | 신규 | `create_mission`, `complete_mission`(함수 안에서 `detection` 불러오기), `cancel_mission`, `summary_of`(집계 한 번) | S-6, S-8, S-9, S-11, P1, P3 |
| `blog/detection.py` | 신규 | 모델 로드, `letterbox`, `count_objects`(objectness 선거르기·NMS·개수), 기준값 상수. 기존 `views.py`의 검출 코드를 옮기고 고친다 | S-8, P2 |
| `blog/api/__init__.py` | 신규 | 빈 파일 | — |
| `blog/api/urls.py` | 신규 | `SimpleRouter`에 `PostViewSet` 등록, A6·A7·A8·A9·A10 경로 | 계약 API, R8 |
| `blog/api/posts.py` | 신규 | `PostViewSet`(목록·조회·생성 믹스인, 액션별 역할, 가정 범위 `get_queryset`, `create`는 `save_detection` 호출) | S-4, S-7, S-13 |
| `blog/api/board.py` | 신규 | `alert`(A6), `summary`(A9) | S-5, S-9 |
| `blog/api/missions.py` | 신규 | `mission_of`, `mission_create`(A7), `mission_complete`(A8), `mission_cancel`(A10) | S-6, S-8, S-11 |
| `blog/api/serializers.py` | 신규 | 기존 `blog/serializers.py`를 옮기고 필드 확장(`label`·`family` 제외), 읽기 전용 지정 | S-3, S-7 |
| `blog/api/permissions.py` | 신규 | `RolePermission`과 `IsEdge`·`IsEducator`·`IsChild`·`IsMember` | S-1 |
| `blog/serializers.py` | 삭제 | `api/serializers.py`로 옮김 | — |
| `blog/web.py` | 신규 | 서버 관리 화면. 구성이 정해지기 전까지 `post_list`, `post_detail`(운영자 전용 `staff_member_required`, 모든 가정). 기존 `views.py`의 웹 뷰를 옮기고 고친다 | S-10 |
| `blog/views.py` | 삭제 | 웹 뷰는 `web.py`로, API는 `api/`로, 검출 코드는 `detection.py`로 옮김. `receive_frame`·`detect_labels`·`post_new`·`post_edit`·`js_test`·`MAX_FRAME`·사진 크기 정리는 옮기지 않고 버림 | 폐기, R2~R4 |
| `blog/urls.py` | 수정 | 서버 관리 화면 경로(`''`, `post/<int:pk>/`)와 `api_root/` → `blog.api.urls`. `frame/`·`post/new/`·`post/<int:pk>/edit/`·`js_test/` 삭제 | S-10, 폐기, R2 |
| `blog/forms.py` | 삭제 | `PostForm`을 쓰는 곳이 없어짐 | S-10 |
| `blog/admin.py` | 수정 | `FamilyAdmin`+`ProfileInline`, 가정·역할 열을 단 `UserAdmin`, 가정 열·필터를 단 `PostAdmin` | S-10, S-12 |
| `blog/templates/blog/base.html` | 수정 | 작성(+) 링크를 운영자 이름·관리자 페이지 링크·관리자 로그아웃 버튼(POST 폼)으로 바꿈 | S-10 |
| `blog/templates/blog/post_list.html` | 수정 | 상태 배지, 가정 이름, 정리 대상 (구성이 정해지기 전까지의 최소 화면) | S-10 |
| `blog/templates/blog/post_detail.html` | 수정 | 수정(연필) 링크 삭제 | S-10 |
| `blog/templates/blog/post_edit.html` | 삭제 | 작성·수정 화면 삭제 | S-10 |
| `blog/templates/blog/js_test.html` | 삭제 | 연습 페이지 삭제 | R2 |
| `blog/static/css/blog.css` | 수정 | 상태 배지 색 3개 추가, `.save`·`.top-menu` 삭제 | S-10, R6 |
| `blog/tests.py` | 삭제 | `blog/tests/` 패키지로 다시 씀(6.5) | R10 |
| `blog/tests/` | 신규 | `base.py`, `test_posts.py`, `test_board.py`, `test_missions.py`, `test_web.py` (6.5) | R10 |
| `mysite/settings.py` | 수정 | 인증·권한 클래스, `JSONRenderer`만 두기, `PAGE_SIZE` 삭제. `SECRET_KEY`·`DEBUG`를 환경변수로(4.6) | S-1, R9 |
| `manage.py` | 수정 | `DJANGO_DEBUG=1` 기본값(4.6) | — |
| `socket_server/` | 폴더 삭제 | 패킷 캡처 실습 도구. 어느 파트도 쓰지 않고 8000번 포트가 `runserver`와 겹친다. 초기 정리에서 삭제함 | R1 |
| `media/images/2026/`, `media/images/pig.png` | 삭제 | 옛 사진 파일(1.3의 4번). 초기 정리에서 삭제함 | R7 |
| `db.sqlite3` | 삭제 | 침입 기록 시절 데이터. 초기 정리에서 삭제함. 구현 후 `migrate`로 새로 만든다 | — |

바꾸지 않는 파일: `mysite/urls.py`(A1 경로와 `blog.urls` 포함 그대로), `yolov5/`, `media/images/default_error.png`, `blog/migrations/0001~0004`.

### 6.4 구현 후 확인 방법

요구조건 6장의 완료 판정을 서버 쪽에서 다음 순서로 확인한다. 엣지·앱 없이 `curl`이나 DRF 테스트 클라이언트로 재현할 수 있다.

**준비**: 운영자 계정으로 관리자 페이지에서 가정 A(교육자·아이·엣지)와 가정 B(교육자·아이)를 만든다(5.4). 아래에서 따로 적지 않으면 모두 가정 A의 계정이다.

1. **인증**: 토큰 없이 `GET /api_root/Post/` → 401 (S-1). 토큰을 붙여 `PATCH /api_root/Post/<id>/` → 405 (A5 없음). 응답 Post에 `label`과 가정 필드가 없음.
2. **역할** (S-1, 요구조건 6장 12번):
   - 아이로 A6·A7·A10 → 403. 교육자로 A8 → 403.
   - 교육자·아이로 A2 → 403. 엣지로 A3·A4·A6·A9 → 403.
   - 가정에 넣지 않은 계정과 운영자 계정으로 A3 → 403.
   - 아이로 A9 → `role: child`, 교육자로 A9 → `role: educator`.
3. **게시와 덮어쓰기**: 옛 게시물만 있는 DB에서 엣지로 `targets={"book": 2}` 게시 → 201(옛 게시물은 가정이 없어 덮어쓰지 않음). 교육자 `GET /api_root/alert/`가 `[]`.
4. `targets={"book": 2, "cup": 1}` 게시 → 200, 같은 `id`. `GET /api_root/Post/?status=detected`가 1건이고 이전 사진 파일이 `media/images/`에서 없어짐. 알림 1건(`post_id`, `targets`, `total` 3, `image`, `detected_date`). `{"book": 3}`을 게시해도 200, 알림 1건 (요구조건 6장 1·2번).
5. **미션 생성**: 교육자로 본문 없이 `POST /api_root/mission/` → 201, `status: todo`, A6이 `[]`가 됨. 이어서 엣지가 게시하면 201로 새 `detected` Post가 생기고 미션의 `targets`·사진은 그대로임.
6. 책 2권만 찍힌 사진으로 아이가 A8 → `matched: false`, `detected: {"book": 2, "cup": 0}`, `status: todo`.
7. 책 2권과 컵 1개가 찍힌 사진으로 아이가 A8 → `matched: true`, `status: done`. 아이의 A9 `today_stamps`·`total_stamps`가 1 늘어남.
8. `{"book": 4}`를 올리고 미션을 만든 뒤 `{"book": 3}`을 게시 → A6이 `[]`. 그 미션을 A8로 `done`으로 만든 뒤 `{"book": 3}`을 다시 게시 → 알림 1건 (요구조건 6장 6번).
9. **미션 취소** (S-11, 요구조건 3.3절 취소 규칙):
   - `detected` Post가 없을 때: `{"book": 3}`으로 미션을 만들고 바로 교육자가 취소 → 200, 응답 `id`가 미션의 `id`이고 `status: detected`. A6에 다시 알림 1건.
   - `detected` Post가 있을 때: 미션을 만든 뒤 엣지가 `{"book": 3}`을 게시하고 교육자가 취소 → 200, 응답은 엣지가 올린 `detected` Post. 미션 Post와 그 사진 파일이 없어지고, `detected` Post는 여전히 1건.
   - 두 경우 모두 A9의 `todo_count`가 1 줄고 스탬프는 그대로.
10. **가정 분리** (S-13, 요구조건 6장 11번): 가정 A에 알림과 미션이 있는 상태에서
    - 가정 B 교육자의 A6 → `[]`, A3 → `[]`, A9 `todo_count` → 0.
    - 가정 B 교육자로 가정 A의 Post 번호를 A4·A10에, 가정 B 아이로 A8에 → 모두 404.
11. **서버 관리 화면과 관리자 페이지** (S-10). 서버 관리 화면의 구성이 정해지면 이 항목을 다시 쓴다.
    - 로그인 없이 `/`를 열면 관리자 페이지 로그인 화면으로 감.
    - 교육자·아이·엣지 계정으로는 관리자 로그인이 되지 않아 서버 관리 화면에 들어갈 수 없음.
    - 운영자로 로그인하면 `/`에 가정 A·B의 기록과 가정이 없는 옛 게시물이 모두 가정 이름·상태·정리 대상과 함께 보이고, 작성·수정 링크가 없음. 가정 B의 `/post/<id>/`도 열림.
    - `/post/new/`·`/js_test/`·`/api_root/`·`/login/`은 404.
    - 교육자 계정으로 `/admin/`에 들어갈 수 없음. 운영자 계정으로는 가정·역할이 표시된 사용자 목록과, 가정·상태로 거를 수 있는 게시물 목록이 보임.
    - 관리자 페이지에서 가정 A에 두 번째 교육자를 넣으려 하면 저장되지 않음(S-12).

### 6.5 테스트 (`blog/tests/`)

지금의 `tests.py` 11개 테스트는 모두 없앨 기능(`post/new/`, `edit`, `publish()`, `/api_root/`)이나 바뀌는 동작(토큰 없는 API 호출, `author`를 보내는 게시, 로그인 없는 웹 목록)을 검사해 구현 후에는 전부 실패한다(7장 R10). 지우고 6.4의 순서를 입구 묶음별 테스트 파일로 옮긴다.

| 파일 | 다루는 것 (6.4의 번호) |
| :--- | :--- |
| `tests/base.py` | 공통 준비: 가정 A(교육자·아이·엣지)·가정 B(교육자·아이)를 `Family`·`Profile`로 만들고 계정마다 토큰을 만든다. 작은 JPEG를 만드는 도우미. `@override_settings(MEDIA_ROOT=임시 폴더)` |
| `tests/test_posts.py` | `api/posts`: 인증(1), A2·A3·A4의 역할(2), 게시와 덮어쓰기·이전 사진 삭제(3·4), 가정 분리의 A3·A4(10) |
| `tests/test_board.py` | `api/board`: A6·A9의 역할과 `role`(2), 알림 조건(3·4·8), 가정 분리의 A6·A9(10) |
| `tests/test_missions.py` | `api/missions`: A7·A8·A10의 역할(2), 미션 생성(5), 취소 두 경우(9), 가정 분리의 A8·A10(10) |
| `tests/test_web.py` | `web`·`admin`: 운영자만 들어오는지, 모든 가정이 보이는지, 없앤 경로 404, 관리자 페이지 접근(11). 서버 관리 화면의 구성이 정해지면 다시 쓴다 |

- DRF `APIClient`의 `credentials()`로 토큰을 붙인다. A2의 사진은 Pillow로 만든 작은 JPEG를 `SimpleUploadedFile`로 보낸다. 서버 관리 화면은 `base.py`에서 운영자(`is_staff`) 계정을 하나 더 만들어 Django `Client.force_login()`으로 로그인한다.
- **사진 파일이 실제 `media/`에 쌓이거나 지워지지 않게** `base.py`의 테스트 기반 클래스에 임시 `MEDIA_ROOT`를 건다. 덮어쓰기·취소 때 이전 사진이 지워지는지도 이 임시 폴더에서 확인한다.
- **A8 판정이 필요한 8번은** 미션 상태를 테스트 안에서 직접 `done`으로 바꿔 이어 간다. 아이의 A8 권한(2번)과 다른 가정 404(10번)는 사진 판정까지 가기 전에 결정되므로 검출 결과와 상관없이 자동으로 확인된다.
- **수동 확인으로 남기는 것**: 6.4의 6·7번. 검출 결과가 실제 사진에 달려 있어 테스트 데이터로 고정하기 어렵다. 책·컵을 찍은 사진으로 A8을 직접 호출해 확인한다.
- `python manage.py test blog`로 실행한다. 자동 테스트는 판정까지 가는 A8을 부르지 않으므로 검출 모델을 적재하지 않는다(P1).

---

## 7. 불필요한 부분 정리와 최적화

현재 서버 폴더와 확정된 계약·다른 파트의 설계(`../Edge_System/DESIGN.md`, `../Client_System/DESIGN.md`)를 함께 보고, 지금 서비스에 쓰이지 않는 부분과 줄일 수 있는 처리를 정리했다. 사용자가 전부 반영하기로 해 1~6장 본문에 넣었다(7.5). 이 절은 각 항목의 근거를 남긴다. 계약과 요구조건은 바꾸지 않는다.

### 7.1 측정값 (현재 venv, 이 PC)

| 항목 | 값 | 의미 |
| :--- | :--- | :--- |
| `import cv2` | 약 0.74초 | 기존 `views.py`는 맨 위에서 불러 `manage.py` 명령마다 들었다 |
| ONNX 모델 적재 | 약 0.2초 | 위와 같다 |
| 추론 1회(`forward`) | 약 150 ~ 230ms | A8 처리 시간의 대부분 |
| 전처리(레터박스 + blob) | 약 8 ~ 11ms | |
| 후처리(25200행 전체 점수 계산) | 약 7ms | |
| 후처리(objectness로 먼저 거른 뒤 계산) | 약 0.3ms | 7.3의 P2 |

### 7.2 없애도 되는 부분

| 번호 | 대상 | 지금 쓰이지 않는 근거 | 제안 |
| :--- | :--- | :--- | :--- |
| R1 | `socket_server/` 폴더 전체 | HTTP 패킷을 받아 파일로 남기는 실습용 도구다. 서버·앱·엣지 어느 코드도 참조하지 않는다. 같은 8000번 포트를 써서 `runserver`와 함께 띄울 수도 없다 | 폴더 삭제. 초기 정리에서 삭제함 |
| R2 | `js_test` 뷰·경로·`js_test.html` | 숫자 맞추기 연습 페이지로, 서비스 흐름·요구조건(S-10 열람 전용)과 관계없다 | 삭제 |
| R3 | A2의 사진 크기 정리(`shrink_image`, `MAX_FRAME`, `exif_transpose`) | 엣지는 사진을 가로 640px 이하로 줄여 OpenCV로 저장해 올린다(엣지 설계 3.3절). 1280px를 넘는 일이 없고 EXIF 회전 정보도 없다. 그런데 기존 방식은 `exif_transpose`가 매번 사진 전체를 디코드한다. 덮어쓰기 이후 A2는 구성이 바뀔 때마다 오므로 가장 자주 불리는 쓰기 경로다 | 이전 설계의 `shrink_image` 호출과 함수, `MAX_FRAME` 삭제. 받은 파일을 그대로 저장 |
| R4 | A8의 `ImageOps.exif_transpose` | 앱은 미리보기 화면(`getBitmap`)을 긴 변 640px JPEG로 만들어 보낸다(앱 설계). 비트맵에서 만든 JPEG에는 회전 정보가 없다 | 삭제. 연 사진을 바로 `count_objects`에 넘긴다 |
| R5 | `Post.publish()` 메서드 | 웹 작성 화면이 없어졌고, A2가 `published_date`를 직접 채운다. 쓰는 곳은 옛 `tests.py`뿐이다 | 삭제 |
| R6 | `blog.css`의 `.save`, `.top-menu` 규칙 | 각각 `post_edit.html`의 저장 버튼과 `base.html`의 작성(+) 링크에만 쓰였다. 둘 다 5.3에서 없앤다 | 두 규칙 삭제 |
| R7 | `media/images/pig.png`, `media/images/2026/` 아래 옛 사진 | `pig.png`는 어디서도 참조하지 않는다. `2026/` 아래는 침입 기록 시절 게시물의 사진이다. 관리자 페이지에서 게시물을 지워도 사진 파일은 남는다 | 1.3의 4번에서 삭제. `default_error.png`는 모델 기본값이라 남긴다. 초기 정리에서 삭제함 |
| R8 | DRF `DefaultRouter`의 API 루트(`/api_root/`)와 `.json` 같은 형식 접미사 경로 | 계약에 없고 어느 파트도 부르지 않는다 | `routers.SimpleRouter()`로 바꾼다. `/api_root/Post/...` 경로는 그대로다 |
| R9 | DRF 브라우저용 화면(`BrowsableAPIRenderer`) | 인증을 토큰 하나로만 받으므로(4.1) 브라우저에서는 어차피 401이 나 쓸 수 없다 | `REST_FRAMEWORK`에 `'DEFAULT_RENDERER_CLASSES': ['rest_framework.renderers.JSONRenderer']`를 둔다. 응답 JSON은 같다 |
| R10 | 지금의 `tests.py` 11개 테스트 | 모두 없앨 기능(`post/new/`, `edit`, `publish()`)이나 바뀌는 동작(토큰 없는 API 호출, `author`를 보내는 게시)을 검사한다. 구현 후에는 전부 실패한다 | 지우고 6.4의 확인 순서를 테스트로 다시 쓴다(사진 판정은 실제 사진이 필요해 수동 확인으로 남긴다) |

### 7.3 줄일 수 있는 처리

| 번호 | 대상 | 이전 설계 | 제안 | 효과 |
| :--- | :--- | :--- | :--- | :--- |
| P1 | 검출 모델 적재 시점 | 검출 코드를 뷰 모듈 맨 위에서 불러, 서버 시작과 `migrate`·`createsuperuser` 같은 모든 `manage.py` 명령에서 `cv2`와 모델을 읽는다 | `services/missions.complete_mission()` 안에서 `from ..detection import count_objects`로 불러 첫 A8 때 한 번만 읽는다. 파이썬이 모듈을 캐시하므로 두 번째부터는 비용이 없다 | 관리 명령과 서버 시작마다 약 1초 절약. 대신 서버를 켠 뒤 첫 A8만 약 1초 늦다 |
| P2 | 후처리 점수 계산 | 25200행 × 80종 전체에 `objectness × 클래스 확률`을 계산한 뒤 거른다 | 클래스 신뢰도는 objectness보다 클 수 없으므로 `out = out[out[:, 4] > CONF_THRESHOLD]`로 먼저 거르고 계산한다. 결과는 같다 | 후처리 약 7ms → 0.3ms (A8 전체의 약 4%) |
| P3 | A9 집계 쿼리 | `total_stamps`와 `today_stamps`를 `aggregate` 두 번으로 구한다 | `aggregate(total=Sum('reward_points'), today=Sum('reward_points', filter=Q(completed_date__date=timezone.localdate())))` 한 번으로 구한다 | 쿼리 3회 → 2회 |

### 7.4 검토했지만 그대로 두는 것

| 대상 | 두는 이유 |
| :--- | :--- |
| `yolov5s.onnx`(29MB)를 더 작은 모델로 바꾸기 | 추론이 A8 시간의 대부분이지만, 엣지가 `yolov5s`로 정리 대상을 센다. 서버만 작은 모델을 쓰면 같은 물건을 다르게 셀 수 있다. A8은 셔터를 누를 때만 불리므로 150ms 수준이면 충분하다 |
| 입력 크기 640을 줄이기 | 위와 같은 이유이고, ONNX 파일 입력이 640으로 고정돼 있다 |
| `status` 필드 DB 인덱스 | 모든 쿼리가 `family`로 먼저 걸러진다. 외래 키에는 Django가 인덱스를 만들고, 한 가정 안에서는 `detected` 한 건과 천천히 쌓이는 미션뿐이다 |
| 마이그레이션 0001~0004 합치기(squash) | 기존 DB에 이미 적용돼 있어 합쳐도 얻는 것이 없고 적용 기록이 꼬일 수 있다 |
| `image`의 기본값 `images/default_error.png` | 엣지는 항상 사진을 보내 쓰이지 않지만, 빼려면 마이그레이션이 하나 더 필요하다. 남겨도 비용이 없다 |
| `staticfiles`·`sessions`·`messages` 앱과 미들웨어 | 관리자 페이지(5.4)와 서버 관리 화면(5.1)이 쓴다 |

### 7.5 본문에 반영한 곳

| 항목 | 반영한 곳 |
| :--- | :--- |
| R1 `socket_server/` 삭제 | 6.3 파일 목록 |
| R2 `js_test` 삭제 | 2.0 라우팅, 5.3, 6.3 |
| R3 A2 사진 크기 정리 삭제 | 2.2의 5번, 6.3 |
| R4 A8 회전 보정 삭제 | 2.8의 3번 |
| R5 `publish()` 삭제 | 1.2, 6.3 |
| R6 `blog.css` 규칙 삭제 | 5.3, 6.3 |
| R7 옛 사진 파일 삭제 | 1.3의 4번, 6.3 |
| R8 `SimpleRouter` | 2.0 라우팅, 6.4의 11번 |
| R9 `JSONRenderer`만 두기 | 4.1, 6.3 |
| R10 테스트 다시 쓰기 | 6.5 |
| P1 검출 모듈을 A8 규칙 안에서 불러오기 | 2.8의 4번, 3장 첫머리, 6.2 의존 규칙 6 |
| P2 objectness로 먼저 거르기 | 3.2 코드와 3번 |
| P3 A9 집계 한 번 | 2.9 |

---

## 8. 계약 변경 제안

### 8.1 교육자 웹 블로그를 운영자의 서버 관리 화면으로 바꾼다 — 반영 완료

- 사용자 지시: "교육자 웹 블로그를 관리자가 서버를 관리하는 용도로 변경한다." / "관리 화면 변경만 반영하고 세부적으로 어떤 내용을 구성할지는 나중에 정한다."
- 기획 세션이 승인해 루트 `CLAUDE.md`의 폐기 항목, 요구조건 S-10·3.8 표·시나리오 C·기대효과, 구성도 두 개를 고쳤다.
- 이 문서에 반영한 곳: 0장 S-10 행, 1.1(운영자), 1.2(`Post.NEWEST_FIRST`), 1.3의 3번, 2.0(경로, 입구의 일, 가정 범위), 4.1(웹 로그인 설정 삭제), 4.2·4.4·4.5, 5장 전체, 6.1·6.2(`web` → `models`), 6.3, 6.4의 11번, 6.5의 `test_web.py`, 7.4.
- 정해 둔 것: 운영자(`is_staff`)만 들어오고 로그인은 관리자 페이지 것을 쓴다. 모든 가정을 다룬다. 읽기만 하고, 고치거나 지우는 일은 관리자 페이지에서 한다.
- **아직 정하지 않은 것: 서버 관리 화면의 구성.** 정해질 때까지 기존 웹 블로그의 목록·상세를 모든 가정에 대해 보여주는 최소 화면만 둔다(5.1·5.2).

### 8.2 다른 파트가 알아야 할 서버의 선택

계약은 바꾸지 않지만 다른 파트가 알아야 할 서버의 선택은 아래와 같다. 6장의 모듈 구성은 서버 내부 구조라 URL과 응답은 바뀌지 않는다.

- **역할이 맞지 않으면 403, 다른 가정의 Post 번호는 404다.** 토큰이 없으면 401이다(4.2, 4.3).
- **A9의 `role`로 교육자와 아이를 가른다.** `is_staff`는 더 이상 내보내지 않고, 가정 계정에는 켜지 않는다.
- **엣지 계정이 가정에 들어가 있지 않으면 A2가 403이다.** 운영자가 관리자 페이지에서 가정에 넣은 뒤(5.4) 엣지를 시작한다. 기존 엣지 계정도 가정에 넣어야 한다.
- **`PATCH`·`PUT`·`DELETE /api_root/Post/<id>/`는 405가 된다.** 수정·삭제 경로를 만들지 않았다. 기존 앱의 삭제는 A10 미션 취소로 바뀌었다.
- **A10 응답의 `id`는 요청한 미션의 `id`와 다를 수 있다.** 가정에 `detected` Post가 이미 있으면 미션을 지우고 그 `detected` Post를 돌려주기 때문이다.
- **A2의 `author`·`published_date`는 보내도 무시된다.** 서버가 토큰 사용자와 받은 시각으로 채우고, 가정도 엣지 계정의 가정으로 채운다.
- **A7은 요청 본문을 읽지 않는다.** 앱이 무엇을 보내도 그 가정의 현재 `detected` Post가 미션이 된다.
- **A2로 덮어쓰면 이전 사진 파일을 지운다.** 직전 알림의 `image` URL은 덮어쓴 뒤 열리지 않으므로, 앱은 알림을 다시 조회해 새 URL을 쓴다.
- **응답은 JSON만 준다.** 브라우저용 API 화면과 `/api_root/` 목차 페이지는 없다.
- **서버를 켠 뒤 첫 A8은 약 1초 늦다.** 검출 모델을 그때 처음 적재한다.
- **완료 판정의 신뢰도 기준은 0.25, NMS IoU는 0.45다.** 엣지 YOLOv5의 기본값과 같게 맞췄다. 엣지 세션이 기준값을 바꾸면 서버도 같이 맞추는 편이 좋다.
