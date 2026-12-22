package iq.wasla.profiles;

import java.util.List;

/** One page of creator search results, newest first. */
public record CreatorSearchView(List<CreatorCardView> items, long total, int page, int pageSize, int pageCount) {
}
