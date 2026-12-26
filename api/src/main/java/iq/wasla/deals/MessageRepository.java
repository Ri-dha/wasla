package iq.wasla.deals;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

// Transactional so a call from outside a transaction still runs with the caller's RLS context.
@Transactional(readOnly = true)
public interface MessageRepository extends JpaRepository<Message, UUID> {

    List<Message> findByDealIdOrderByCreatedAtDescSeqDesc(UUID dealId, Limit limit);

    @Query("""
            select m from Message m where m.dealId = :dealId
              and (m.createdAt < :at or (m.createdAt = :at and m.seq < :seq))
            order by m.createdAt desc, m.seq desc
            """)
    List<Message> findBefore(UUID dealId, Instant at, long seq, Limit limit);

    @Query(value = "select exists (select 1 from message_attachments a where a.file_id = :fileId)", nativeQuery = true)
    boolean isAttached(UUID fileId);

    /** FR-03: whether {@code userId} reads the thread the file is attached in: a party, or an admin while the deal is disputed. */
    @Query(value = """
            select exists (select 1 from message_attachments a
                           join messages m on m.id = a.message_id
                           join deals d on d.id = m.deal_id
                           where a.file_id = :fileId
                             and (exists (select 1 from brand_profiles b where b.id = d.brand_profile_id and b.user_id = :userId)
                                  or exists (select 1 from creator_profiles c where c.id = d.creator_profile_id and c.user_id = :userId)
                                  or (:admin and d.state = 'DISPUTED')))
            """, nativeQuery = true)
    boolean readsAttachment(UUID fileId, UUID userId, boolean admin);

    /**
     * Rows of deal id and count: what {@code userId}, a party, has not read of each deal. Left
     * out: the opening line, their own messages and the system lines their own side caused.
     */
    @Query(value = """
            select m.deal_id, count(*) from messages m
            join deals d on d.id = m.deal_id
            left join brand_profiles b on b.id = d.brand_profile_id and b.user_id = :userId
            left join deal_read_marks r on r.deal_id = m.deal_id and r.user_id = :userId
            where m.deal_id in (:dealIds)
              and m.system_event is distinct from 'deal_created'
              and not (m.kind = 'USER' and m.author_user_id = :userId)
              and not (m.kind = 'SYSTEM' and m.author_party is not null
                       and m.author_party = case when b.id is not null then 'BRAND' else 'CREATOR' end)
              and (r.last_read_at is null or m.created_at > r.last_read_at)
            group by m.deal_id
            """, nativeQuery = true)
    List<Object[]> countUnread(Collection<UUID> dealIds, UUID userId);

    /** Across every deal {@code userId} is a party of; an admin is a party of none. */
    @Query(value = """
            select count(*) from messages m
            join deals d on d.id = m.deal_id
            left join brand_profiles b on b.id = d.brand_profile_id and b.user_id = :userId
            left join deal_read_marks r on r.deal_id = m.deal_id and r.user_id = :userId
            where app.is_deal_party(d.brand_profile_id, d.creator_profile_id)
              and m.system_event is distinct from 'deal_created'
              and not (m.kind = 'USER' and m.author_user_id = :userId)
              and not (m.kind = 'SYSTEM' and m.author_party is not null
                       and m.author_party = case when b.id is not null then 'BRAND' else 'CREATOR' end)
              and (r.last_read_at is null or m.created_at > r.last_read_at)
            """, nativeQuery = true)
    long countUnreadTotal(UUID userId);

    /**
     * Moves the mark to the newest message of the deal. Every writer holds the deal's row lock, so
     * a message committed later is also dated later and stays unread.
     */
    @Transactional
    @Modifying
    @Query(value = """
            insert into deal_read_marks (deal_id, user_id, last_read_at)
            select :dealId, :userId, coalesce((select max(m.created_at) from messages m where m.deal_id = :dealId), now())
            on conflict (deal_id, user_id) do update
                set last_read_at = greatest(deal_read_marks.last_read_at, excluded.last_read_at), updated_at = now()
            """, nativeQuery = true)
    void markRead(UUID dealId, UUID userId);
}
