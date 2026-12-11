package com.brewery.web.services;

import com.brewery.web.dto.formdata.RegisterFormData;
import com.brewery.web.model.User;
import com.brewery.web.model.record.RecordStatus;
import com.brewery.web.model.user.UserIdsByEmail;
import com.brewery.web.model.user.UserIdsByUsername;
import com.brewery.web.repositories.UserTableRepository;
import com.brewery.web.repositories.user.UserIdsByEmailRepository;
import com.brewery.web.repositories.user.UserIdsByUsernameRepository;
import com.brewery.web.repositories.user.UsersByVerificationStatusRepository;
import com.brewery.web.repositories.user.UsersByCompanyRepository;
import com.brewery.web.repositories.user.UsersByCompanyVerificationStatusRepository;
import com.datastax.oss.driver.api.core.cql.ResultSet;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class UserWriteOperationsTest {
    @Mock UserTableRepository repo;
    @Mock UserIdsByEmailRepository emailRepository;
    @Mock UserIdsByUsernameRepository usernameRepository;
    @Mock UsersByVerificationStatusRepository verificationRepository;
    @Mock UsersByCompanyRepository companyRepository;
    @Mock UsersByCompanyVerificationStatusRepository companyVerificationRepository;
    @Mock UserRolesService userRolesService;
    @InjectMocks UserTableService service;

    private final User user = User.builder().withUserId(UUID.randomUUID())
            .withEmail("before@example.com").withUsername("before")
            .withStatus(RecordStatus.ACTIVE).withAccountVerificationStatus(User.VerificationStatus.PENDING)
            .withCompanyId(UUID.randomUUID()).withPassword("existing-hash").build();

    @Test
    void loginMakesOnlyTwoPartialWritesWithoutReadingOrSavingTheWholeUser() {
        Instant loginDate = Instant.parse("2026-10-26T12:00:00Z");
        UUID token = UUID.randomUUID();

        User updated = service.recordLogin(user, loginDate, token);

        verify(repo).recordLogin(user.getUserId(), loginDate, token);
        verify(verificationRepository).recordLogin(user.getUserId(), User.VerificationStatus.PENDING,
                RecordStatus.ACTIVE, loginDate);
        verifyNoMoreInteractions(repo, verificationRepository);
        verifyNoInteractions(companyRepository, companyVerificationRepository);
        verifyNoInteractions(emailRepository, usernameRepository);
        assertThat(updated.getLastLoginDate()).isEqualTo(loginDate);
        assertThat(updated.getAuthApiToken()).isEqualTo(token);
        assertThat(updated.getPassword()).isEqualTo("existing-hash");
        assertThat(updated.getCompanyId()).isEqualTo(user.getCompanyId());
        assertThat(user.getLastLoginDate()).isNull();
    }

    @Test
    void profileEditUpdatesTheExistingRowsWithoutDeletingAnUnchangedVerificationKey() {
        when(repo.findById(user.getUserId())).thenReturn(Optional.of(user));

        User updated = service.updateProfile(user.getUserId(), "First", "Last", "First Last", "en", "UTC");

        verify(repo).updateProfile(eq(user.getUserId()), eq("First"), eq("Last"), eq("First Last"),
                eq("en"), eq("UTC"), any());
        verify(verificationRepository).updateProfile(eq(user.getUserId()), eq(User.VerificationStatus.PENDING),
                eq(RecordStatus.ACTIVE), eq("First"), eq("Last"), eq("First Last"), eq("en"), eq("UTC"), any());
        verify(verificationRepository, never()).delete(any());
        verify(repo, never()).save(any(User.class));
        verifyNoInteractions(emailRepository, usernameRepository);
        assertThat(updated.getPassword()).isEqualTo(user.getPassword());
        assertThat(updated.getFullName()).isEqualTo("First Last");
    }

    @Test
    void emailChangeReplacesItsLookupWithoutTouchingUsernameLookup() {
        when(repo.findById(user.getUserId())).thenReturn(Optional.of(user));

        service.changeEmail(user.getUserId(), "after@example.com");

        verify(repo).changeEmail(eq(user.getUserId()), eq("after@example.com"), any());
        var saved = ArgumentCaptor.forClass(UserIdsByEmail.class);
        var deleted = ArgumentCaptor.forClass(UserIdsByEmail.class);
        verify(emailRepository).save(saved.capture());
        verify(emailRepository).delete(deleted.capture());
        assertThat(saved.getValue().getEmail()).isEqualTo("after@example.com");
        assertThat(deleted.getValue().getEmail()).isEqualTo("before@example.com");
        assertThat(deleted.getValue().getUserId()).isEqualTo(user.getUserId());
        verify(verificationRepository).changeEmail(eq(user.getUserId()), eq(User.VerificationStatus.PENDING),
                eq(RecordStatus.ACTIVE), eq("after@example.com"), any());
        verifyNoInteractions(usernameRepository);
        verify(repo, never()).save(any(User.class));
    }

    @Test
    void usernameChangeReplacesItsLookupWithoutTouchingEmailLookup() {
        when(repo.findById(user.getUserId())).thenReturn(Optional.of(user));

        service.changeUsername(user.getUserId(), "after");

        var deleted = ArgumentCaptor.forClass(UserIdsByUsername.class);
        verify(usernameRepository).delete(deleted.capture());
        assertThat(deleted.getValue().getUsername()).isEqualTo("before");
        verify(verificationRepository).changeUsername(eq(user.getUserId()), eq(User.VerificationStatus.PENDING),
                eq(RecordStatus.ACTIVE), eq("after"), any());
        verifyNoInteractions(emailRepository);
        verify(repo, never()).save(any(User.class));
    }

    @Test
    void unchangedEmailOrVerificationStatusDoesNotWriteAnything() {
        when(repo.findById(user.getUserId())).thenReturn(Optional.of(user));

        service.changeEmail(user.getUserId(), user.getEmail());
        service.changeVerificationStatus(user.getUserId(), user.getAccountVerificationStatus());

        verify(repo, never()).save(any(User.class));
        verifyNoInteractions(emailRepository, usernameRepository, verificationRepository);
    }

    @Test
    void registrationCompletionDoesNotRewriteUnchangedIdentityLookups() {
        User pending = user.toBuilder().withPassword(null).build();
        RegisterFormData form = new RegisterFormData("First", "Last", user.getUsername(), user.getEmail(), "test-password");
        ResultSet result = mock(ResultSet.class);
        when(result.wasApplied()).thenReturn(true);
        when(repo.completeRegistration(eq(user.getUserId()), any(), eq(user.getEmail()),
                eq(user.getUsername()), anyString(), eq("First"), eq("Last"), eq("First Last"))).thenReturn(result);

        assertThat(service.authenticateRegisteredUser(pending, form)).isTrue();

        verifyNoInteractions(emailRepository, usernameRepository);
        verify(repo, never()).save(any(User.class));
        verify(verificationRepository).save(argThat(projection ->
                projection.getAccountVerificationStatus() == User.VerificationStatus.VERIFIED));
    }

    @Test
    void concurrentRegistrationDoesNotRewriteProjections() {
        User pending = user.toBuilder().withPassword(null).build();
        RegisterFormData form = new RegisterFormData("First", "Last", user.getUsername(), user.getEmail(), "test-password");
        when(repo.completeRegistration(any(), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(mock(ResultSet.class));

        assertThat(service.authenticateRegisteredUser(pending, form)).isFalse();
        verifyNoInteractions(emailRepository, usernameRepository, verificationRepository,
                companyRepository, companyVerificationRepository);
    }

    @Test
    void userWithoutARegistrationPasswordCannotLogIn() {
        when(repo.findById(user.getUserId())).thenReturn(Optional.of(user.toBuilder().withPassword(null).build()));

        assertThat(service.getUserByIdAndPassword(user.getUserId(), "test-password")).isNull();
        verifyNoInteractions(userRolesService);
    }
}
