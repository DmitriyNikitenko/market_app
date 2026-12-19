import os


# The application creates its SQLAlchemy engine on import.
# Unit tests replace the session and never connect to this database.
os.environ.setdefault("POSTGRES_USER", "promo_test")
os.environ.setdefault("POSTGRES_PASSWORD", "promo_test")
os.environ.setdefault("POSTGRES_DB", "promo_test")
