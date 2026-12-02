-- Remove the foreign key explicitly declared in V2. Keep its supporting index.
ALTER TABLE brand_knowledge
    DROP FOREIGN KEY fk_knowledge_active_revision;
