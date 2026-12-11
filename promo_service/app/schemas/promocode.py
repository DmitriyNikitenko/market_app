from decimal import Decimal
from typing import Literal

from pydantic import BaseModel, Field


class ApplyPromoRequest(BaseModel):
    code: str = Field(min_length=1, max_length=50)
    cart_total: Decimal


class ApplyPromoResponse(BaseModel):
    is_valid: bool
    code: str
    discount_type: Literal["percent", "fixed"] | None = None
    discount_amount: float = 0.0
    fixed_discount_value: float | None = None
    percent_discount_value: float | None = None
    final_total: float
    message: str