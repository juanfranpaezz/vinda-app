package com.vinda.vinda.service.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.vinda.vinda.model.entity.DeviceToken;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.DevicePlatform;
import com.vinda.vinda.repository.DeviceTokenRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.client.RestTemplate;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * M14-07 (2026-04-25): backend coordination for mobile B8 deviceId dedup.
 *
 * Validates that ExpoPushServiceImpl.registerToken deduplicates rows by (user, device)
 * when mobile sends deviceId, instead of (user, token). Without this, an Expo push token
 * rotation on the same physical device would create a duplicate row, causing the user to
 * receive every notification twice (or N times across rotations) until Expo eventually
 * marks the old token DeviceNotRegistered.
 *
 * Also covers backward compat: when deviceId is null (pre-B8 mobile clients), the legacy
 * per-token dedup path must continue to work unchanged.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("ExpoPushServiceImpl — M14-07 device-based deduplication")
class ExpoPushServiceDeviceDedupTest {

    @Mock private DeviceTokenRepository deviceTokenRepository;
    @Mock private RestTemplate restTemplate;
    @Mock private ObjectMapper objectMapper;

    @InjectMocks
    private ExpoPushServiceImpl service;

    private UserAccount user1;
    private UserAccount user2;
    private static final String DEVICE_A = "ios-vendor-AAAA-AAAA-AAAA-AAAA";
    private static final String DEVICE_B = "ios-vendor-BBBB-BBBB-BBBB-BBBB";
    private static final String TOKEN_OLD = "ExponentPushToken[OLD-AAA111]";
    private static final String TOKEN_NEW = "ExponentPushToken[NEW-BBB222]";

    @BeforeEach
    void setUp() {
        user1 = UserAccount.builder().id(101L).email("alice@example.com").build();
        user2 = UserAccount.builder().id(202L).email("bob@example.com").build();
    }

    @Nested
    @DisplayName("registerToken WITH deviceId (B8+ path)")
    class WithDeviceId {

        @Test
        @DisplayName("Same user + same device + token rotation → UPDATE in place, no duplicate row")
        void tokenRotationOnSameDeviceUpdatesInPlace() {
            // Arrange: device A previously registered with TOKEN_OLD
            DeviceToken existingRow = DeviceToken.builder()
                    .id(1L)
                    .userAccount(user1)
                    .token(TOKEN_OLD)
                    .platform(DevicePlatform.IOS)
                    .deviceId(DEVICE_A)
                    .build();
            when(deviceTokenRepository.findByUserAccountAndDeviceId(user1, DEVICE_A))
                    .thenReturn(Optional.of(existingRow));
            // No conflicting row owns TOKEN_NEW
            when(deviceTokenRepository.findByToken(TOKEN_NEW)).thenReturn(Optional.empty());

            // Act: re-register same device with rotated token
            service.registerToken(user1, TOKEN_NEW, "IOS", DEVICE_A);

            // Assert: row was updated (not a new insert)
            ArgumentCaptor<DeviceToken> savedCaptor = ArgumentCaptor.forClass(DeviceToken.class);
            verify(deviceTokenRepository, times(1)).save(savedCaptor.capture());
            DeviceToken saved = savedCaptor.getValue();
            assertThat(saved.getId())
                    .as("Must reuse the existing row id, not create a new one")
                    .isEqualTo(1L);
            assertThat(saved.getToken()).isEqualTo(TOKEN_NEW);
            assertThat(saved.getDeviceId()).isEqualTo(DEVICE_A);
            assertThat(saved.getUserAccount().getId()).isEqualTo(101L);
            // No fallback to legacy lookup
            verify(deviceTokenRepository, never()).existsByTokenAndUserAccount(any(), any());
        }

        @Test
        @DisplayName("Same user + DIFFERENT devices → 2 rows (one INSERT, no overwrite)")
        void differentDevicesYieldTwoRows() {
            // Arrange: device A already registered, device B is new for this user
            DeviceToken rowA = DeviceToken.builder()
                    .id(10L)
                    .userAccount(user1)
                    .token(TOKEN_OLD)
                    .platform(DevicePlatform.IOS)
                    .deviceId(DEVICE_A)
                    .build();
            // First call: device A unchanged → noop save (touch updatedAt)
            when(deviceTokenRepository.findByUserAccountAndDeviceId(user1, DEVICE_A))
                    .thenReturn(Optional.of(rowA));
            // Second call: device B has no existing row → INSERT
            when(deviceTokenRepository.findByUserAccountAndDeviceId(user1, DEVICE_B))
                    .thenReturn(Optional.empty());
            when(deviceTokenRepository.findByToken(TOKEN_NEW)).thenReturn(Optional.empty());

            // Act
            service.registerToken(user1, TOKEN_OLD, "IOS", DEVICE_A); // existing — refresh
            service.registerToken(user1, TOKEN_NEW, "IOS", DEVICE_B); // new device — insert

            // Assert: 2 saves total (refresh A + insert B), each with the correct deviceId
            ArgumentCaptor<DeviceToken> savedCaptor = ArgumentCaptor.forClass(DeviceToken.class);
            verify(deviceTokenRepository, times(2)).save(savedCaptor.capture());
            assertThat(savedCaptor.getAllValues())
                    .extracting(DeviceToken::getDeviceId)
                    .as("Each save must target a distinct device — never collapse two devices into one row")
                    .containsExactly(DEVICE_A, DEVICE_B);
            assertThat(savedCaptor.getAllValues())
                    .extracting(DeviceToken::getToken)
                    .containsExactly(TOKEN_OLD, TOKEN_NEW);
        }

        @Test
        @DisplayName("Token reassignment across users for same physical device evicts stale row")
        void tokenReassignmentAcrossUsersEvictsStaleRow() {
            // Arrange: TOKEN_NEW currently belongs to user2 (e.g., shared device handed over).
            // user1 now registers DEVICE_A with TOKEN_NEW.
            when(deviceTokenRepository.findByUserAccountAndDeviceId(user1, DEVICE_A))
                    .thenReturn(Optional.empty());
            DeviceToken otherUserRow = DeviceToken.builder()
                    .id(77L)
                    .userAccount(user2)
                    .token(TOKEN_NEW)
                    .platform(DevicePlatform.IOS)
                    .deviceId("some-other-device")
                    .build();
            when(deviceTokenRepository.findByToken(TOKEN_NEW)).thenReturn(Optional.of(otherUserRow));

            // Act
            service.registerToken(user1, TOKEN_NEW, "IOS", DEVICE_A);

            // Assert: stale mapping deleted before insert, then INSERT for user1+DEVICE_A
            verify(deviceTokenRepository, times(1)).delete(otherUserRow);
            ArgumentCaptor<DeviceToken> savedCaptor = ArgumentCaptor.forClass(DeviceToken.class);
            verify(deviceTokenRepository, times(1)).save(savedCaptor.capture());
            assertThat(savedCaptor.getValue().getUserAccount().getId()).isEqualTo(101L);
            assertThat(savedCaptor.getValue().getDeviceId()).isEqualTo(DEVICE_A);
        }
    }

    @Nested
    @DisplayName("registerToken WITHOUT deviceId (legacy / pre-B8 path)")
    class WithoutDeviceId {

        @Test
        @DisplayName("Token already exists for user → skip (legacy idempotent behaviour)")
        void legacySkipWhenAlreadyExists() {
            when(deviceTokenRepository.existsByTokenAndUserAccount(TOKEN_OLD, user1)).thenReturn(true);

            service.registerToken(user1, TOKEN_OLD, "ANDROID", null);

            verify(deviceTokenRepository, never()).save(any());
            // Must NOT touch the device-based path
            verify(deviceTokenRepository, never()).findByUserAccountAndDeviceId(any(), any());
        }

        @Test
        @DisplayName("Blank deviceId is treated as null (defensive against mobile sending '')")
        void blankDeviceIdFallsBackToLegacy() {
            when(deviceTokenRepository.existsByTokenAndUserAccount(TOKEN_OLD, user1)).thenReturn(true);

            service.registerToken(user1, TOKEN_OLD, "ANDROID", "   ");

            verify(deviceTokenRepository, never()).findByUserAccountAndDeviceId(any(), any());
        }
    }

    @Nested
    @DisplayName("unregisterToken")
    class Unregister {

        @Test
        @DisplayName("With deviceId: deletes (user, device) row even if local token rotated")
        void unregisterByDevicePreferred() {
            DeviceToken row = DeviceToken.builder()
                    .id(5L)
                    .userAccount(user1)
                    .token(TOKEN_NEW) // server has the rotated token
                    .deviceId(DEVICE_A)
                    .platform(DevicePlatform.IOS)
                    .build();
            when(deviceTokenRepository.findByUserAccountAndDeviceId(user1, DEVICE_A))
                    .thenReturn(Optional.of(row));

            // Mobile sends an old token (its local copy) but the right deviceId
            service.unregisterToken(user1, TOKEN_OLD, DEVICE_A);

            verify(deviceTokenRepository).delete(row);
            // Should not need the token-based fallback when device row was found
            verify(deviceTokenRepository, never()).findByToken(any());
        }

        @Test
        @DisplayName("Without deviceId: falls back to legacy token-based lookup")
        void unregisterLegacyByToken() {
            DeviceToken row = DeviceToken.builder()
                    .id(8L)
                    .userAccount(user1)
                    .token(TOKEN_OLD)
                    .platform(DevicePlatform.ANDROID)
                    .build();
            when(deviceTokenRepository.findByToken(TOKEN_OLD)).thenReturn(Optional.of(row));

            service.unregisterToken(user1, TOKEN_OLD, null);

            verify(deviceTokenRepository).delete(row);
        }

        @Test
        @DisplayName("Cross-user attempt is rejected (defense-in-depth)")
        void crossUserUnregisterRejected() {
            DeviceToken otherUserRow = DeviceToken.builder()
                    .id(99L)
                    .userAccount(user2)
                    .token(TOKEN_OLD)
                    .platform(DevicePlatform.IOS)
                    .build();
            when(deviceTokenRepository.findByToken(TOKEN_OLD)).thenReturn(Optional.of(otherUserRow));

            // user1 tries to unregister a token owned by user2
            service.unregisterToken(user1, TOKEN_OLD, null);

            verify(deviceTokenRepository, never()).delete(any(DeviceToken.class));
        }
    }

    /**
     * Sanity: end-to-end demonstration of the regression this story fixes.
     * Before M14-07: 2 rows for the same physical device → sendPushToUser sends 2 pushes.
     * After M14-07: 1 row → 1 push. We assert at the repository write level only (push HTTP
     * dispatch is covered by other tests; this guards the dedup invariant directly).
     */
    @Test
    @DisplayName("Regression guard: 3 sequential token rotations → still 1 logical row per device")
    void rotationsConvergeToSingleRow() {
        // First rotation creates the row
        when(deviceTokenRepository.findByUserAccountAndDeviceId(user1, DEVICE_A))
                .thenReturn(Optional.empty())
                .thenReturn(Optional.of(seedRow(1L, user1, "tok-1", DEVICE_A)))
                .thenReturn(Optional.of(seedRow(1L, user1, "tok-2", DEVICE_A)));
        when(deviceTokenRepository.findByToken(any())).thenReturn(Optional.empty());

        service.registerToken(user1, "tok-1", "IOS", DEVICE_A);
        service.registerToken(user1, "tok-2", "IOS", DEVICE_A);
        service.registerToken(user1, "tok-3", "IOS", DEVICE_A);

        ArgumentCaptor<DeviceToken> savedCaptor = ArgumentCaptor.forClass(DeviceToken.class);
        verify(deviceTokenRepository, times(3)).save(savedCaptor.capture());
        // All saves must reuse id=1 (the original row) — no INSERTs after the first
        var ids = savedCaptor.getAllValues().stream().map(DeviceToken::getId).toList();
        assertThat(ids)
                .as("After the initial INSERT, every rotation must UPDATE id=1 — never INSERT a new row")
                .containsExactly(null, 1L, 1L); // first save() is the INSERT (id assigned by DB), rest are UPDATEs
    }

    private DeviceToken seedRow(Long id, UserAccount user, String token, String deviceId) {
        return DeviceToken.builder()
                .id(id)
                .userAccount(user)
                .token(token)
                .platform(DevicePlatform.IOS)
                .deviceId(deviceId)
                .build();
    }

    /**
     * Helper used elsewhere if needed — kept to avoid wide test refactor when adding more cases.
     */
    @SuppressWarnings("unused")
    private Map<String, Object> emptyData() {
        return new HashMap<>();
    }
}
