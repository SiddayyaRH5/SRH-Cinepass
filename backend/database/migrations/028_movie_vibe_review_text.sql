-- Store written feedback with each verified CinePass Vibe verdict.
-- Existing verdict rows are retained; legacy rows receive an empty note.
ALTER TABLE movie_vibe_votes
    ADD COLUMN review_text VARCHAR(2000) NOT NULL DEFAULT '' AFTER verdict;
