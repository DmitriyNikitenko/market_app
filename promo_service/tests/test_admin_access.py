import pytest
from fastapi import HTTPException

from app.api.v1.admin_promocodes import require_promo_admin


@pytest.mark.parametrize("role", ["OWNER", "ADMIN"])
def test_promo_admin_roles_are_allowed(role):
    require_promo_admin(role)


@pytest.mark.parametrize(
    "role",
    ["STAFF", "USER", None],
    ids=["staff", "user", "missing-role"],
)
def test_other_roles_are_forbidden(role):
    with pytest.raises(HTTPException) as error:
        require_promo_admin(role)

    assert error.value.status_code == 403
