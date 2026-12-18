package edu.campus.budget.security;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.userdetails.UsernameNotFoundException;

class DatabaseUserDetailsServiceTest {
    private final UserAccountMapper mapper = mock(UserAccountMapper.class);
    private final DatabaseUserDetailsService service = new DatabaseUserDetailsService(mapper);

    @Test
    void loadsRolesAndDisabledStatus() {
        when(mapper.findByUsername("alice")).thenReturn(new UserAccount(1L, "alice", "hash", false));
        when(mapper.findRoleCodes(1L)).thenReturn(List.of("OWNER", "REVIEWER"));
        var user = service.loadUserByUsername("alice");
        assertFalse(user.isEnabled());
        assertEquals("hash", user.getPassword());
        assertTrue(user.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ROLE_OWNER")));
        assertTrue(user.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ROLE_REVIEWER")));
    }

    @Test
    void missingUserIsRejected() {
        assertThrows(UsernameNotFoundException.class, () -> service.loadUserByUsername("missing"));
        verify(mapper, never()).findRoleCodes(anyLong());
    }
}
