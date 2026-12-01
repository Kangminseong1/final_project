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
