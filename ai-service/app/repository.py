from dataclasses import dataclass
import psycopg
from pgvector.psycopg import register_vector


@dataclass
class BookVectorRecord:
    book_id: int
    title: str
    author: str
    category: str | None
    publish_year: int | None
    stock: int
    total_copies: int
    content: str
    embedding: list[float]


@dataclass
class SimilarBookMatch:
    book_id: int
    title: str
    author: str
    category: str | None
    publish_year: int | None
    stock: int
    total_copies: int
    similarity: float


class PgVectorBookRepository:
    """aidb PostgreSQL + pgvector üzerinde kitap vektörlerini saklar ve benzerlik araması yapar."""

    def __init__(self, host: str, port: int, dbname: str, user: str, password: str):
        self._host = host
        self._port = port
        self._dbname = dbname
        self._user = user
        self._password = password

    def _connect(self, dbname: str | None = None, autocommit: bool = False):
        return psycopg.connect(
            host=self._host,
            port=self._port,
            dbname=dbname or self._dbname,
            user=self._user,
            password=self._password,
            autocommit=autocommit,
        )

    def ensure_schema(self) -> None:
        # Eski docker volume'unda aidb henüz yoksa postgres veritabanı üzerinden oluştur
        with self._connect(dbname="postgres", autocommit=True) as admin_conn:
            exists = admin_conn.execute(
                "SELECT 1 FROM pg_database WHERE datname = %s",
                (self._dbname,),
            ).fetchone()
            if exists is None:
                admin_conn.execute(f'CREATE DATABASE "{self._dbname}"')

        with self._connect(autocommit=True) as conn:
            conn.execute("CREATE EXTENSION IF NOT EXISTS vector")
            register_vector(conn)
            conn.execute(
                """
                CREATE TABLE IF NOT EXISTS book_embeddings (
                    book_id BIGINT PRIMARY KEY,
                    title TEXT NOT NULL,
                    author TEXT NOT NULL,
                    category TEXT,
                    publish_year INTEGER,
                    stock INTEGER NOT NULL DEFAULT 0,
                    total_copies INTEGER NOT NULL DEFAULT 0,
                    content TEXT NOT NULL,
                    embedding vector(384) NOT NULL,
                    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
                )
                """
            )

    def count(self) -> int:
        with self._connect() as conn:
            row = conn.execute("SELECT COUNT(*) FROM book_embeddings").fetchone()
            return int(row[0]) if row else 0

    def replace_all_books(self, rows: list[BookVectorRecord]) -> int:
        with self._connect() as conn:
            register_vector(conn)
            with conn.transaction():
                if not rows:
                    conn.execute("DELETE FROM book_embeddings")
                    return 0

                active_ids = [row.book_id for row in rows]
                conn.execute(
                    "DELETE FROM book_embeddings WHERE NOT (book_id = ANY(%s))",
                    (active_ids,),
                )
                for row in rows:
                    conn.execute(
                        """
                        INSERT INTO book_embeddings (
                            book_id, title, author, category, publish_year,
                            stock, total_copies, content, embedding, updated_at
                        )
                        VALUES (%s, %s, %s, %s, %s, %s, %s, %s, %s, CURRENT_TIMESTAMP)
                        ON CONFLICT (book_id) DO UPDATE SET
                            title = EXCLUDED.title,
                            author = EXCLUDED.author,
                            category = EXCLUDED.category,
                            publish_year = EXCLUDED.publish_year,
                            stock = EXCLUDED.stock,
                            total_copies = EXCLUDED.total_copies,
                            content = EXCLUDED.content,
                            embedding = EXCLUDED.embedding,
                            updated_at = CURRENT_TIMESTAMP
                        """,
                        (
                            row.book_id,
                            row.title,
                            row.author,
                            row.category,
                            row.publish_year,
                            row.stock,
                            row.total_copies,
                            row.content,
                            row.embedding,
                        ),
                    )
            return len(rows)

    def search_similar(self, query_vector: list[float], limit: int = 3) -> list[SimilarBookMatch]:
        with self._connect() as conn:
            register_vector(conn)
            rows = conn.execute(
                """
                SELECT
                    book_id,
                    title,
                    author,
                    category,
                    publish_year,
                    stock,
                    total_copies,
                    1 - (embedding <=> %s::vector) AS similarity
                FROM book_embeddings
                ORDER BY embedding <=> %s::vector
                LIMIT %s
                """,
                (query_vector, query_vector, limit),
            ).fetchall()
            return [
                SimilarBookMatch(
                    book_id=int(r[0]),
                    title=str(r[1]),
                    author=str(r[2]),
                    category=r[3],
                    publish_year=r[4],
                    stock=int(r[5]),
                    total_copies=int(r[6]),
                    similarity=float(r[7]),
                )
                for r in rows
            ]
