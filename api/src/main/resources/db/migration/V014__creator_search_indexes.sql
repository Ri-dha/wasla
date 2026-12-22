-- V014: indexes for creator search (THE-17 S-02, FR-15, NFR-02).

-- Trigram matching makes "name or bio contains this text" an index scan.
create extension if not exists pg_trgm;

-- The expression must stay the one CreatorSearchService searches.
create index creator_profiles_search_text_idx on creator_profiles
    using gin ((display_name || ' ' || coalesce(person_name, '') || ' ' || coalesce(bio, '')) gin_trgm_ops);
create index creator_profiles_newest_idx on creator_profiles (created_at desc, id);
create index creator_profiles_country_idx on creator_profiles (country);
create index creator_profile_niches_niche_idx on creator_profile_niches (niche_id, creator_profile_id);
create index creator_profile_languages_language_idx on creator_profile_languages (language_id, creator_profile_id);
create index rate_cards_price_idx on rate_cards (creator_profile_id, price);
