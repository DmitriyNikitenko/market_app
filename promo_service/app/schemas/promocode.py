from datetime import datetime
from decimal import Decimal
from typing import Annotated, Literal

from pydantic import AwareDatetime, BaseModel, ConfigDict, Field, StringConstraints, field_validator, model_validator

from app.models.promocode import DiscountType


PromoCodeText = Annotated[str, StringConstraints(min_length=1, max_length=50)]
Money = Annotated[Decimal, Field(ge=0, max_digits=10, decimal_places=2)]
Discount = Annotated[Decimal, Field(gt=0, max_digits=10, decimal_places=2)]


class PromoCreate(BaseModel):
    model_config = ConfigDict(extra="forbid")

    code: PromoCodeText
    discount_type: DiscountType
    discount_value: Discount
    min_order_amount: Money = Decimal("0.00")
    max_discount_amount: Money | None = None
    is_active: bool = True
    valid_until: AwareDatetime | None = None

    @field_validator("code", mode="before")
    @classmethod
    def normalize_code(cls, value):
        return value.strip().upper() if isinstance(value, str) else value

    @model_validator(mode="after")
    def validate_percentage(self):
        if self.discount_type == DiscountType.PERCENT and self.discount_value > 100:
            raise ValueError("Процент скидки не может быть больше 100")
        return self


class PromoPatch(BaseModel):
    model_config = ConfigDict(extra="forbid")

    code: str | None = None
    discount_type: DiscountType | None = None
    discount_value: Discount | None = None
    min_order_amount: Money | None = None
    max_discount_amount: Money | None = None
    is_active: bool | None = None
    valid_until: AwareDatetime | None = None


class PromoRead(BaseModel):
    model_config = ConfigDict(from_attributes=True)

    id: int
    code: str
    discount_type: DiscountType
    discount_value: Decimal
    min_order_amount: Decimal | None
    max_discount_amount: Decimal | None
    is_active: bool
    valid_until: datetime | None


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
