from hmac import compare_digest
from typing import Annotated

from fastapi import APIRouter, Depends, Header, HTTPException, Response
from pydantic import ValidationError
from sqlalchemy import select
from sqlalchemy.exc import IntegrityError
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.config import settings
from app.core.database import get_db
from app.models.promocode import PromoCode
from app.schemas.promocode import PromoCreate, PromoPatch, PromoRead


def require_promo_admin(
    gateway_secret: Annotated[str | None, Header(alias="X-Internal-Secret")] = None,
    role: Annotated[str | None, Header(alias="X-User-Role")] = None,
):
    secret = settings.INTERNAL_SECRET
    if not secret or not gateway_secret or not compare_digest(secret.encode(), gateway_secret.encode()):
        raise HTTPException(403, "Управление промокодами доступно через Gateway")
    if role not in {"OWNER", "ADMIN"}:
        raise HTTPException(403, "Недостаточно прав для управления промокодами")


router = APIRouter(
    prefix="/promocodes",
    tags=["admin promocodes"],
    dependencies=[Depends(require_promo_admin)],
)
Database = Annotated[AsyncSession, Depends(get_db)]


async def find_promo(db: AsyncSession, promo_id: int) -> PromoCode:
    promo = await db.get(PromoCode, promo_id)
    if promo is None:
        raise HTTPException(404, "Промокод не найден")
    return promo


async def save_promo(db: AsyncSession, promo: PromoCode) -> PromoCode:
    try:
        await db.commit()
    except IntegrityError as error:
        await db.rollback()
        if getattr(error.orig, "sqlstate", None) == "23505":
            raise HTTPException(409, "Промокод с таким кодом уже существует") from error
        raise
    await db.refresh(promo)
    return promo


@router.get("", response_model=list[PromoRead])
async def list_promos(db: Database):
    return (await db.scalars(select(PromoCode).order_by(PromoCode.id.desc()))).all()


@router.get("/{promo_id}", response_model=PromoRead)
async def get_promo(promo_id: int, db: Database):
    return await find_promo(db, promo_id)


@router.post("", response_model=PromoRead, status_code=201)
async def create_promo(payload: PromoCreate, db: Database):
    promo = PromoCode(**payload.model_dump())
    db.add(promo)
    return await save_promo(db, promo)


@router.patch("/{promo_id}", response_model=PromoRead)
async def update_promo(promo_id: int, payload: PromoPatch, db: Database):
    promo = await find_promo(db, promo_id)
    fields = payload.model_dump(exclude_unset=True)
    current = PromoRead.model_validate(promo).model_dump(exclude={"id"})
    # Старые записи могут не иметь минимальной суммы.
    if current["min_order_amount"] is None:
        current["min_order_amount"] = 0
    try:
        updated = PromoCreate.model_validate(current | fields)
    except ValidationError as error:
        raise HTTPException(422, error.errors()[0]["msg"]) from error
    for field in fields:
        setattr(promo, field, getattr(updated, field))
    return await save_promo(db, promo)


@router.delete("/{promo_id}", status_code=204)
async def delete_promo(promo_id: int, db: Database):
    await db.delete(await find_promo(db, promo_id))
    await db.commit()
    return Response(status_code=204)
