package iq.wasla.deals;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import iq.wasla.common.audit.AuditLogService;
import iq.wasla.common.ratelimit.RateLimiter;
import iq.wasla.common.security.CurrentUser;
import iq.wasla.common.web.ApiException;
import iq.wasla.deals.MessageViews.MessagePageView;
import iq.wasla.deals.MessageViews.MessageView;
import iq.wasla.deals.MessageViews.SystemLineView;
import iq.wasla.deals.MessageViews.UnreadView;
import iq.wasla.files.FilePurpose;
import iq.wasla.files.FileService;
import iq.wasla.files.FileView;
import iq.wasla.profiles.BrandProfileService;
import iq.wasla.profiles.BrandRefView;
import iq.wasla.profiles.CreatorProfileService;
import iq.wasla.profiles.CreatorRefView;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Limit;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * PRD D6, FR-03, FR-23: a deal's thread. Its two parties read it and write in it while the deal is
 * negotiating, active, in review or disputed; an admin reads it only while the deal is disputed. Row-level
 * security holds the same rules. System lines are written by the database (V027).
 */
@Service
class MessageService {

    static final int MAX_BODY_LENGTH = 2000;
    static final int MAX_ATTACHMENTS = 5;
    static final int DEFAULT_PAGE = 50;
    static final int MAX_PAGE = 100;

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final TypeReference<LinkedHashMap<String, Object>> PARAMS = new TypeReference<>() {
    };

    record SendRequest(String body, List<String> attachmentFileIds) {
    }

    /** A page as it was read inside the reader's transaction, newest first. */
    private record Loaded(Deal deal, List<Message> newestFirst, boolean hasMore, Map<UUID, FileView> files) {
    }

    private final MessageRepository messages;
    private final DealRepository deals;
    private final DealParties parties;
    private final BrandProfileService brands;
    private final CreatorProfileService creators;
    private final FileService files;
    private final AuditLogService audit;
    private final RateLimiter rateLimiter;
    private final int sendsPerMinute;
    private final TransactionTemplate tx;

    MessageService(MessageRepository messages, DealRepository deals, DealParties parties, BrandProfileService brands,
            CreatorProfileService creators, FileService files, AuditLogService audit, RateLimiter rateLimiter,
            @Value("${wasla.messages.per-minute}") int sendsPerMinute, TransactionTemplate tx) {
        this.messages = messages;
        this.deals = deals;
        this.parties = parties;
        this.brands = brands;
        this.creators = creators;
        this.files = files;
        this.audit = audit;
        this.rateLimiter = rateLimiter;
        this.sendsPerMinute = sendsPerMinute;
        this.tx = tx;
    }

    /**
     * A page of the thread ending just before the message {@code before}, or at the newest. Reading
     * marks the whole thread read for a party. FR-03: an admin's reading is audited.
     */
    MessagePageView list(UUID dealId, UUID before, int limit) {
        UUID userId = CurrentUser.id();
        Loaded loaded = tx.execute(s -> {
            Deal deal = deals.findById(dealId).orElseThrow(DealService::notFound);
            Party party = parties.of(deal, userId).orElse(null);
            if (party == null) {
                if (!isAdmin() || deal.getState() != DealState.DISPUTED) {
                    throw DealService.notFound();
                }
                audit.record("deal", dealId, "thread_read_by_admin", deal.getState().name(), deal.getState().name());
            }
            List<Message> found;
            if (before == null) {
                found = messages.findByDealIdOrderByCreatedAtDescSeqDesc(dealId, Limit.of(limit + 1));
            } else {
                Message cursor = messages.findById(before).filter(message -> message.getDealId().equals(dealId))
                        .orElseThrow(() -> ApiException.invalidField("before", "This is not a message of the deal"));
                found = messages.findBefore(dealId, cursor.getCreatedAt(), cursor.getSeq(), Limit.of(limit + 1));
            }
            boolean hasMore = found.size() > limit;
            List<Message> page = hasMore ? found.subList(0, limit) : found;
            if (party != null) {
                messages.markRead(dealId, userId);
            }
            return new Loaded(deal, page, hasMore, files.views(attachmentIds(page)));
        });
        List<MessageView> views = views(loaded.deal(), loaded.newestFirst(), loaded.files());
        return new MessagePageView(views.reversed(), loaded.hasMore());
    }

    /** FR-23, NFR-05: text, files the sender uploaded as message attachments, or both. */
    MessageView send(UUID dealId, SendRequest request) {
        UUID userId = CurrentUser.id();
        rateLimiter.check("message-send:" + userId, sendsPerMinute, Duration.ofMinutes(1));
        String body = request == null || request.body() == null ? "" : request.body().strip();
        List<String> fileIds = request == null || request.attachmentFileIds() == null ? List.of() : request.attachmentFileIds();
        if (body.length() > MAX_BODY_LENGTH) {
            throw ApiException.invalidField("body", "Keep the message to " + MAX_BODY_LENGTH + " characters");
        }
        if (fileIds.size() > MAX_ATTACHMENTS) {
            throw ApiException.invalidField("attachmentFileIds", "Attach up to " + MAX_ATTACHMENTS + " files");
        }
        if (body.isEmpty() && fileIds.isEmpty()) {
            throw ApiException.invalidField("body", "Write a message or attach a file");
        }
        Loaded loaded = tx.execute(s -> {
            Deal deal = deals.findByIdForUpdate(dealId).orElseThrow(DealService::notFound);
            Party party = parties.of(deal, userId).orElseThrow(DealService::notFound);
            if (!open(deal.getState())) {
                throw new ApiException(HttpStatus.CONFLICT, "invalid_state",
                        "Nothing more is written in the thread of a deal that is " + deal.getState().json());
            }
            // Inside this transaction a file is read as the sender, who reads only their own.
            Set<UUID> attachments = new LinkedHashSet<>();
            for (String fileId : fileIds) {
                UUID id = files.requireOwnedFile(parse(fileId), userId, FilePurpose.MESSAGE_ATTACHMENT).getId();
                if (!attachments.add(id) || messages.isAttached(id)) {
                    throw new ApiException(HttpStatus.BAD_REQUEST, "file_not_allowed", "This file cannot be used here");
                }
            }
            Message sent = messages.saveAndFlush(new Message(dealId, userId, party, body, List.copyOf(attachments)));
            return new Loaded(deal, List.of(sent), false, files.views(attachments));
        });
        return views(loaded.deal(), loaded.newestFirst(), loaded.files()).get(0);
    }

    /** What the signed-in user has not read across their deals; 0 for an admin. */
    UnreadView unreadTotal() {
        return new UnreadView(messages.countUnreadTotal(CurrentUser.id()));
    }

    /** Unread per deal for {@code userId}, for the deals that have any. Call inside a transaction. */
    Map<UUID, Integer> unread(Collection<UUID> dealIds, UUID userId) {
        return dealIds.isEmpty() ? Map.of() : messages.countUnread(dealIds, userId).stream()
                .collect(Collectors.toMap(row -> (UUID) row[0], row -> ((Number) row[1]).intValue()));
    }

    static boolean open(DealState state) {
        return state == DealState.NEGOTIATING || state == DealState.ACTIVE || state == DealState.IN_REVIEW
                || state == DealState.DISPUTED;
    }

    /** Call outside a transaction: the names come with logos and photos, which are read as system. */
    private List<MessageView> views(Deal deal, List<Message> found, Map<UUID, FileView> fileViews) {
        BrandRefView brand = deal.shown(brands.refs(List.of(deal.getBrandProfileId())).get(deal.getBrandProfileId()));
        CreatorRefView creator = deal.shown(creators.refs(List.of(deal.getCreatorProfileId())).get(deal.getCreatorProfileId()));
        Map<Party, String> names = Map.of(Party.BRAND, brand == null ? "" : brand.name(),
                Party.CREATOR, creator == null ? "" : creator.displayName());
        return found.stream().map(message -> {
            String author = message.getAuthorParty() == null ? "" : names.get(message.getAuthorParty());
            SystemLineView system = null;
            if (message.getKind() == MessageKind.SYSTEM) {
                Map<String, Object> params = JSON.readValue(message.getSystemParams(), PARAMS);
                if (message.getAuthorParty() != null) {
                    params.put("actor", author);
                }
                system = new SystemLineView(message.getSystemEvent(), params);
            }
            return new MessageView(message.getId(), message.getDealId(), message.getKind(), message.getAuthorUserId(),
                    message.getAuthorParty(), author, message.getBody(),
                    message.getAttachmentFileIds().stream().map(fileViews::get).filter(java.util.Objects::nonNull).toList(),
                    message.getCreatedAt(), system);
        }).toList();
    }

    private static List<UUID> attachmentIds(List<Message> page) {
        List<UUID> ids = new ArrayList<>();
        page.forEach(message -> ids.addAll(message.getAttachmentFileIds()));
        return ids;
    }

    private static boolean isAdmin() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth != null && auth.getAuthorities().stream().anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
    }

    private static UUID parse(String id) {
        try {
            return UUID.fromString(id.strip());
        } catch (IllegalArgumentException | NullPointerException e) {
            return null;
        }
    }
}
