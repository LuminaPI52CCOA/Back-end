package com.lumina.backend.service.usuario;

import com.lumina.backend.exception.RegraNegocioException;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

@Service
public class GeradorSenhaService {

    private static final String MAIUSCULAS = "ABCDEFGHIJKLMNOPQRSTUVWXYZ";
    private static final String MINUSCULAS = "abcdefghijklmnopqrstuvwxyz";
    private static final String DIGITOS = "0123456789";
    private static final String ESPECIAIS = "!@#$%&*-_=+?";
    private static final String TODOS_CARACTERES = MAIUSCULAS + MINUSCULAS + DIGITOS + ESPECIAIS;
    private static final int TAMANHO_PROVISORIA = 12;
    private static final int TAMANHO_MINIMO_DEFINITIVA = 8;

    private final SecureRandom secureRandom = new SecureRandom();

    public String gerarSenhaProvisoria() {
        List<Character> caracteres = new ArrayList<>(TAMANHO_PROVISORIA);
        caracteres.add(sortear(MAIUSCULAS));
        caracteres.add(sortear(MINUSCULAS));
        caracteres.add(sortear(DIGITOS));
        caracteres.add(sortear(ESPECIAIS));

        for (int i = caracteres.size(); i < TAMANHO_PROVISORIA; i++) {
            caracteres.add(sortear(TODOS_CARACTERES));
        }

        Collections.shuffle(caracteres, secureRandom);

        StringBuilder sb = new StringBuilder(TAMANHO_PROVISORIA);
        for (Character c : caracteres) {
            sb.append(c);
        }
        return sb.toString();
    }

    public void validarPoliticaSenha(String senha) {
        if (senha == null || senha.length() < TAMANHO_MINIMO_DEFINITIVA) {
            throw new RegraNegocioException(
                    "A nova senha deve ter no mínimo " + TAMANHO_MINIMO_DEFINITIVA + " caracteres.");
        }

        boolean temMaiuscula = false;
        boolean temMinuscula = false;
        boolean temDigito = false;
        boolean temEspecial = false;

        for (int i = 0; i < senha.length(); i++) {
            char c = senha.charAt(i);
            if (Character.isWhitespace(c)) {
                throw new RegraNegocioException("A nova senha não pode conter espaços em branco.");
            }
            if (Character.isUpperCase(c)) {
                temMaiuscula = true;
            } else if (Character.isLowerCase(c)) {
                temMinuscula = true;
            } else if (Character.isDigit(c)) {
                temDigito = true;
            } else {
                temEspecial = true;
            }
        }

        if (!temMaiuscula || !temMinuscula || !temDigito || !temEspecial) {
            throw new RegraNegocioException(
                    "A nova senha deve conter letra maiúscula, letra minúscula, número e caractere especial.");
        }
    }

    private char sortear(String alfabeto) {
        return alfabeto.charAt(secureRandom.nextInt(alfabeto.length()));
    }
}
