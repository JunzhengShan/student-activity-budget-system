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
    void memberNeverInheritsWriteAccessFromAnotherRole() {
        when(mapper.findByUsername("reader")).thenReturn(new UserAccount(9L,"reader","hash",true));
        when(mapper.findRoleCodes(9L)).thenReturn(List.of("MEMBER","OWNER","ADMIN"));
        var user=service.loadUserByUsername("reader");
        assertEquals(List.of("ROLE_MEMBER"),user.getAuthorities().stream().map(a -> a.getAuthority()).toList());
    }

    @Test
    void missingUserIsRejected() {
        assertThrows(UsernameNotFoundException.class, () -> service.loadUserByUsername("missing"));
        verify(mapper, never()).findRoleCodes(anyLong());
    }
}
