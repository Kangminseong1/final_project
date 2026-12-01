from django.contrib import admin
from django.contrib.auth.admin import UserAdmin
from django.contrib.auth.models import User
from .models import Family, Post, Profile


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
