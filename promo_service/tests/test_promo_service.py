import json
from datetime import datetime, timezone
from decimal import Decimal
from unittest.mock import AsyncMock, Mock

import pytest
from sqlalchemy.engine import Result
from sqlalchemy.ext.asyncio import AsyncSession

from app.api.v1.promocodes import apply_code
from app.models.promocode import DiscountType, PromoCode
from app.schemas.promocode import ApplyPromoRequest
from app.services.promo_service import validate_and_apply_promo


def make_promo(**overrides) -> PromoCode:
    fields = {
        "code": "TEST",
        "discount_type": DiscountType.PERCENT,
        "discount_value": Decimal("10"),
        "is_active": True,
    }
    return PromoCode(**(fields | overrides))


def mock_session(promo: PromoCode | None = None) -> AsyncMock:
    result = Mock(spec=Result)
    result.scalar_one_or_none.return_value = promo
    session = AsyncMock(spec=AsyncSession)
    session.execute.return_value = result
    return session


@pytest.mark.asyncio
@pytest.mark.parametrize(
    ("promo", "cart_total", "discount", "final_total"),
    [
        (make_promo(min_order_amount=Decimal("480")), "480", 48.00, 432.00),
        (
            make_promo(discount_type=DiscountType.FIXED, discount_value=Decimal("200")),
            "480", 200.00, 280.00,
        ),
        (
            make_promo(discount_value=Decimal("50"), max_discount_amount=Decimal("200")),
            "1000", 200.00, 800.00,
        ),
        (
            make_promo(discount_type=DiscountType.FIXED, discount_value=Decimal("500")),
            "480", 480.00, 0.00,
        ),
        (make_promo(discount_value=Decimal("50")), "99.99", 50.00, 49.99),
    ],
    ids=["percent-at-minimum", "fixed", "max-discount", "discount-above-total", "rounding"],
)
async def test_valid_promo_calculates_discount_and_total(promo, cart_total, discount, final_total):
    session = mock_session(promo)
    request = ApplyPromoRequest(code=promo.code, cart_total=Decimal(cart_total))

    response = await validate_and_apply_promo(session, request)

    session.execute.assert_awaited_once()
    assert response.is_valid
    assert response.code == promo.code
    assert response.discount_type == promo.discount_type.value
    assert response.discount_amount == discount
    assert response.final_total == final_total
    if promo.discount_type == DiscountType.PERCENT:
        assert response.percent_discount_value == float(promo.discount_value)
        assert response.fixed_discount_value is None
    else:
        assert response.fixed_discount_value == float(promo.discount_value)
        assert response.percent_discount_value is None


@pytest.mark.asyncio
@pytest.mark.parametrize(
    ("promo", "message"),
    [
        (None, "Промокод не найден или неактивен"),
        (make_promo(is_active=False), "Промокод не найден или неактивен"),
        (
            make_promo(valid_until=datetime(2000, 1, 1, tzinfo=timezone.utc)),
            "Срок действия промокода истек",
        ),
        (
            make_promo(min_order_amount=Decimal("501.00")),
            "Минимальная сумма заказа для применения: 501.00 ₽",
        ),
    ],
    ids=["missing", "inactive", "expired", "below-minimum"],
)
async def test_invalid_promo_keeps_cart_total(promo, message):
    session = mock_session(promo)
    request = ApplyPromoRequest(code="TEST", cart_total=Decimal("500"))

    response = await validate_and_apply_promo(session, request)

    assert not response.is_valid
    assert response.discount_amount == 0
    assert response.final_total == 500
    assert response.message == message


@pytest.mark.asyncio
async def test_code_is_normalized_before_lookup():
    session = mock_session(make_promo())
    request = ApplyPromoRequest(code="  test  ", cart_total=Decimal("480"))

    response = await validate_and_apply_promo(session, request)

    session.execute.assert_awaited_once()
    query = session.execute.await_args.args[0]
    assert list(query.compile().params.values()) == ["TEST"]
    assert response.code == "TEST"


@pytest.mark.asyncio
async def test_empty_cart_is_rejected_without_database_lookup():
    session = mock_session()
    request = ApplyPromoRequest(code="TEST", cart_total=Decimal("0"))

    response = await apply_code(request, session)

    assert response.status_code == 400
    assert json.loads(response.body) == {"is_valid": False, "message": "Корзина пуста"}
    session.execute.assert_not_awaited()
