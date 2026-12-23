CREATE EXTENSION IF NOT EXISTS vector;
CREATE TABLE IF NOT EXISTS gateway_story_chunks (
  account_key text NOT NULL,
  book_id uuid NOT NULL,
  chapter integer NOT NULL CHECK (chapter BETWEEN 1 AND 1000),
  chunk integer NOT NULL,
  content text NOT NULL,
  embedding vector(1536) NOT NULL,
  generation integer NOT NULL DEFAULT 0,
  PRIMARY KEY (account_key, book_id, chapter, chunk, generation)
);
-- ترقية قواعد قائمة: عمود الجيل وجدول البيانات الوصفية للفهرسة الذرية.
-- الصفوف القديمة تبقى generation=0 وهي الجيل الفعّال الافتراضي.
ALTER TABLE gateway_story_chunks
  ADD COLUMN IF NOT EXISTS generation integer NOT NULL DEFAULT 0;
CREATE TABLE IF NOT EXISTS gateway_story_books (
  account_key text NOT NULL,
  book_id uuid NOT NULL,
  active_generation integer NOT NULL DEFAULT 0,
  staging_generation integer,
  total_chapters integer,
  updated_at timestamptz NOT NULL DEFAULT now(),
  PRIMARY KEY (account_key, book_id)
);
