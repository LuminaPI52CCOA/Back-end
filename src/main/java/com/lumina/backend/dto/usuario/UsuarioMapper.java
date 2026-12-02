package com.lumina.backend.dto.usuario;

import com.lumina.backend.model.Perfil;
import com.lumina.backend.model.Usuario;

import java.util.List;
import java.util.Locale;

public class UsuarioMapper {

    public static UsuarioResponse toDto(Usuario model) {
        if (model == null) {
            return null;
        }

        return new UsuarioResponse(
                model.getIdUsuario(),
                model.getNome(),
                model.getCpf(),
                mascararCpf(model.getCpf()),
                model.getEmail(),
                model.getPerfil() != null ? model.getPerfil().getIdPerfil() : null,
                model.getPerfil() != null ? model.getPerfil().getNome() : null,
                model.getCro(),
                model.getAtivo(),
                model.isPrimeiroAcesso(),
                model.getDataDesativacao()
        );
    }

    public static List<UsuarioResponse> toDto(List<Usuario> entities) {
        return entities.stream()
                .map(UsuarioMapper::toDto)
                .toList();
    }

    public static UsuarioAcessoResponse toAcessoDto(Usuario model, boolean emailEnviado, String avisoEmail) {
        if (model == null) {
            return null;
        }

        return new UsuarioAcessoResponse(
                model.getIdUsuario(),
                model.getNome(),
                model.getCpf(),
                mascararCpf(model.getCpf()),
                model.getEmail(),
                model.getPerfil() != null ? model.getPerfil().getIdPerfil() : null,
                model.getPerfil() != null ? model.getPerfil().getNome() : null,
                model.getCro(),
                model.getAtivo(),
                model.isPrimeiroAcesso(),
                emailEnviado,
                avisoEmail
        );
    }

    public static Usuario of(UsuarioCadastroRequest request) {
        if (request == null) {
            return null;
        }

        Usuario usuario = new Usuario();
        usuario.setNome(request.nome() != null ? request.nome().trim() : null);
        usuario.setCpf(request.cpf() != null ? request.cpf().replaceAll("\\D", "") : null);
        usuario.setEmail(request.email() != null ? request.email().trim().toLowerCase(Locale.ROOT) : null);
        if (request.fkPerfil() != null) {
            usuario.setPerfil(new Perfil(request.fkPerfil(), null));
        }
        usuario.setCro(request.cro() != null ? request.cro().trim() : null);
        usuario.setAtivo(true);
        usuario.setPrimeiroAcesso(true);
        return usuario;
    }

    public static Usuario of(UsuarioLoginDto usuarioLoginDto) {
        if (usuarioLoginDto == null) {
            return null;
        }
        Usuario usuario = new Usuario();
        usuario.setEmail(usuarioLoginDto.email() != null ? usuarioLoginDto.email().trim().toLowerCase(Locale.ROOT) : null);
        usuario.setSenha(usuarioLoginDto.senha());
        return usuario;
    }

    public static UsuarioTokenDto of(Usuario usuario, String token) {
        return new UsuarioTokenDto(
                usuario.getIdUsuario(),
                usuario.getNome(),
                usuario.getEmail(),
                normalizarNomePerfil(usuario),
                usuario.isPrimeiroAcesso(),
                token
        );
    }

    /**
     * Mapeia para o DTO de resposta do login — sem o token.
     *
     * <p>O token não pertence ao body: ele é enviado como cookie HttpOnly
     * via {@code Set-Cookie}. Este DTO carrega apenas os dados necessários
     * para o frontend identificar o usuário na sessão.</p>
     */
    public static UsuarioSessaoDto ofSessao(UsuarioTokenDto tokenDto) {
        return new UsuarioSessaoDto(
                tokenDto.userId(),
                tokenDto.nome(),
                tokenDto.email(),
                tokenDto.perfil(),
                tokenDto.primeiroAcesso()
        );
    }

    public static UsuarioSessaoDto toSessaoDto(Usuario usuario) {
        return new UsuarioSessaoDto(
                usuario.getIdUsuario(),
                usuario.getNome(),
                usuario.getEmail(),
                normalizarNomePerfil(usuario),
                usuario.isPrimeiroAcesso()
        );
    }

    public static UsuarioListarDto of(Usuario usuario) {
        return new UsuarioListarDto(
                usuario.getIdUsuario(),
                usuario.getNome(),
                usuario.getEmail()
        );
    }

    public static String mascararCpf(String cpf) {
        if (cpf == null || cpf.isBlank()) {
            return null;
        }
        String digitos = cpf.replaceAll("\\D", "");
        if (digitos.length() != 11) {
            return "***";
        }
        return "***." + digitos.substring(3, 6) + "." + digitos.substring(6, 9) + "-**";
    }

    private static String normalizarNomePerfil(Usuario usuario) {
        if (usuario.getPerfil() != null && usuario.getPerfil().getNome() != null) {
            return usuario.getPerfil().getNome().trim().toUpperCase(Locale.ROOT);
        }
        return null;
    }
}
