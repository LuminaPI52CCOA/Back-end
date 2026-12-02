package com.lumina.backend.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.lumina.backend.dto.usuario.UsuarioDetalhesDto;
import com.lumina.backend.exception.dto.ErroRespostaDto;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.util.AntPathMatcher;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Bloqueia o acesso a qualquer funcionalidade enquanto o usuário autenticado estiver
 * com troca obrigatória de senha pendente ({@code primeiroAcesso = true}).
 */
public class PrimeiroAcessoFilter extends OncePerRequestFilter {

    public static final String CODIGO_PRIMEIRO_ACESSO_PENDENTE = "PRIMEIRO_ACESSO_PENDENTE";
    public static final String MENSAGEM_PRIMEIRO_ACESSO = "Troca de senha obrigatória no primeiro acesso.";

    private static final AntPathMatcher PATH_MATCHER = new AntPathMatcher();
    private static final List<String> ROTAS_TECNICAS_LIBERADAS = List.of(
            "/error",
            "/error/**",
            "/actuator/health",
            "/actuator/info",
            "/swagger-ui/**",
            "/swagger-ui.html",
            "/custom.css",
            "/swagger-resources/**",
            "/v3/api-docs/**",
            "/webjars/**"
    );

    private final ObjectMapper objectMapper;

    public PrimeiroAcessoFilter(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();

        if (authentication != null
                && authentication.isAuthenticated()
                && authentication.getPrincipal() instanceof UsuarioDetalhesDto detalhes
                && detalhes.isPrimeiroAcesso()
                && !isRotaPermitidaNoPrimeiroAcesso(request)) {

            ErroRespostaDto erro = new ErroRespostaDto(
                    HttpStatus.FORBIDDEN.value(),
                    HttpStatus.FORBIDDEN.getReasonPhrase(),
                    MENSAGEM_PRIMEIRO_ACESSO,
                    request.getRequestURI(),
                    CODIGO_PRIMEIRO_ACESSO_PENDENTE
            );

            response.setStatus(HttpStatus.FORBIDDEN.value());
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            response.setCharacterEncoding(StandardCharsets.UTF_8.name());
            response.getWriter().write(objectMapper.writeValueAsString(erro));
            return;
        }

        filterChain.doFilter(request, response);
    }

    private boolean isRotaPermitidaNoPrimeiroAcesso(HttpServletRequest request) {
        if (HttpMethod.OPTIONS.matches(request.getMethod())) {
            return true;
        }

        String uri = extrairCaminhoNormalizado(request);
        String metodo = request.getMethod();

        if (HttpMethod.POST.matches(metodo) && (
                "/usuarios/primeiro-acesso/senha".equals(uri)
                        || "/usuarios/logout".equals(uri)
                        || "/usuarios/login".equals(uri))) {
            return true;
        }

        for (String padrao : ROTAS_TECNICAS_LIBERADAS) {
            if (PATH_MATCHER.match(padrao, uri)) {
                return true;
            }
        }
        return false;
    }

    private static String extrairCaminhoNormalizado(HttpServletRequest request) {
        String uri = request.getRequestURI();
        String contextPath = request.getContextPath();
        if (contextPath != null && !contextPath.isEmpty() && uri.startsWith(contextPath)) {
            uri = uri.substring(contextPath.length());
        }
        if (uri.length() > 1 && uri.endsWith("/")) {
            uri = uri.substring(0, uri.length() - 1);
        }
        return uri;
    }
}
