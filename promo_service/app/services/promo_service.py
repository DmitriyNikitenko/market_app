from datetime import datetime, timezone
from decimal import Decimal, ROUND_HALF_UP

from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession

from app.models.promocode import DiscountType, PromoCode
from app.schemas.promocode import ApplyPromoRequest, ApplyPromoResponse


def _round_money(value: Decimal) -> Decimal:
    return value.quantize(Decimal("0.01"), rounding=ROUND_HALF_UP)


async def validate_and_apply_promo(
    db: AsyncSession, request: ApplyPromoRequest
) -> ApplyPromoResponse:
    cleaned_code = request.code.strip().upper()
    cart_total = _round_money(request.cart_total)
    cart_total_float = float(cart_total)

    query = select(PromoCode).where(PromoCode.code == cleaned_code)
    result = await db.execute(query)
    promo = result.scalar_one_or_none()

    if not promo or not promo.is_active:
        return ApplyPromoResponse(
            is_valid=False,
            code=cleaned_code,
            final_total=cart_total_float,
            message="Промокод не найден или неактивен",
        )

    if promo.valid_until and promo.valid_until < datetime.now(timezone.utc):
        return ApplyPromoResponse(
            is_valid=False,
            code=cleaned_code,
            final_total=cart_total_float,
            message="Срок действия промокода истек",
        )

    if promo.min_order_amount is not None and cart_total < promo.min_order_amount:
        return ApplyPromoResponse(
            is_valid=False,
            code=cleaned_code,
            final_total=cart_total_float,
            message=f"Минимальная сумма заказа для применения: {promo.min_order_amount} ₽",
        )

    if promo.discount_type == DiscountType.PERCENT:
        discount = (cart_total * promo.discount_value) / Decimal("100")
        if promo.max_discount_amount is not None and discount > promo.max_discount_amount:
            discount = promo.max_discount_amount
    else:
        discount = promo.discount_value

    discount = _round_money(max(Decimal("0.00"), min(discount, cart_total)))
    final_total = cart_total - discount

    return ApplyPromoResponse(
        is_valid=True,
        code=promo.code,
        discount_type=promo.discount_type.value,
        discount_amount=float(discount),
        fixed_discount_value=(
            float(promo.discount_value)
            if promo.discount_type == DiscountType.FIXED
            else None
        ),
        percent_discount_value=(
            float(promo.discount_value)
            if promo.discount_type == DiscountType.PERCENT
            else None
        ),
        final_total=float(final_total),
        message="Промокод успешно применен",
    )
