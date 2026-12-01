package com.proyecto.servicios.service;

import com.proyecto.servicios.model.catalogo.DisponibilidadRequest;
import com.proyecto.servicios.model.catalogo.DisponibilidadResponse;
import com.proyecto.servicios.repositorys.cliente.LoginRepository;
import com.proyecto.servicios.repositorys.cliente.UsuarioRepository;
import com.proyecto.servicios.util.CryptoService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Revisa, mientras el cliente llena el registro, si su correo o su usuario ya están en uso: así el formulario lo
 * avisa en el momento y no hasta enviarlo. Usa las mismas comparaciones que el alta (correo en minúsculas y hash
 * de búsqueda del usuario), por lo que el resultado coincide con lo que respondería POST /api/v1/clientes.
 */
@Service
@RequiredArgsConstructor
public class DisponibilidadRegistroService {

    private final UsuarioRepository usuarioRepository;
    private final LoginRepository loginRepository;
    private final CryptoService cryptoService;

    @Transactional(readOnly = true)
    public DisponibilidadResponse consultar(DisponibilidadRequest request) {
        Boolean correo = null;
        Boolean username = null;
        if (request.getCorreo() != null && !request.getCorreo().isBlank()) {
            correo = !usuarioRepository.existsByCorreo(request.getCorreo().trim().toLowerCase());
        }
        if (request.getUsername() != null && !request.getUsername().isBlank()) {
            username = !loginRepository.existsByUsernameHash(cryptoService.hashBusqueda(request.getUsername().trim()));
        }
        return new DisponibilidadResponse(correo, username);
    }
}
