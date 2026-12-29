package iq.wasla.profiles;

import java.util.List;

/** One page of creator search results: verified creators first, then the chosen sort. */
public record CreatorSearchView(List<CreatorCardView> items, long total, int page, int pageSize, int pageCount) {
}
