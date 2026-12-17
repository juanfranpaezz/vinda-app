package com.vinda.vinda.service;

import com.vinda.vinda.model.dto.admin.ActionTokenRequestDTO;
import com.vinda.vinda.model.dto.admin.ActionTokenResponseDTO;
import com.vinda.vinda.model.dto.admin.ActionTokenVerifyDTO;
import com.vinda.vinda.model.entity.UserAccount;

/**
 * Step-up authentication service for destructive admin operations. (ADMIN-07)
 *
 * Flow:
 * 1. Admin calls request() with their password + target action → receives tokenId + rawToken.
 * 2. Admin calls verify() with tokenId + rawToken + action → returns true if valid.
 *    On success, marks the token used (single-use invariant).
 * 3. Destructive endpoint calls requireValidToken() which invokes verify internally
 *    and throws StepUpRequiredException if no valid token is found.
 */
public interface ActionTokenService {

    /**
     * Issue a new action token after re-authenticating the admin via password check.
     *
     * @param admin the authenticated admin UserAccount (must be ADMINISTRATOR role)
     * @param dto   contains target action name + current password for re-auth
     * @return tokenId + rawToken + TTL — rawToken is plaintext and returned exactly once
     * @throws com.vinda.vinda.exception.BadRequestException if password is wrong or rate limit exceeded
     */
    ActionTokenResponseDTO request(UserAccount admin, ActionTokenRequestDTO dto);

    /**
     * Verify a previously issued action token.
     * On success, marks the token as used (single-use).
     *
     * @param admin   the authenticated admin — token must belong to this user
     * @param dto     tokenId + rawToken + action
     * @return true if the token is valid, unused, within TTL, and action matches
     * @throws com.vinda.vinda.exception.BadRequestException if invalid/expired/used/mismatched
     */
    boolean verify(UserAccount admin, ActionTokenVerifyDTO dto);

    /**
     * Convenience check used by destructive endpoints.
     * Calls verify() and throws StepUpRequiredException if the token is absent or invalid.
     *
     * @param admin       the authenticated admin
     * @param tokenId     ID from the X-Action-Token-Id header (may be null → throws immediately)
     * @param rawToken    plaintext token from X-Action-Token header (may be null → throws immediately)
     * @param action      the action being executed (matched against stored token action)
     */
    void requireValidToken(UserAccount admin, Long tokenId, String rawToken, String action);
}
