/**
 * Outgoing transactional email (SRS EI-05): one {@link iq.wasla.common.mail.EmailSender} chosen
 * by {@code wasla.mail.provider}. Email bodies carry live tokens, so only the dev/test
 * {@code log} sender ever writes one to the log.
 */
package iq.wasla.common.mail;
