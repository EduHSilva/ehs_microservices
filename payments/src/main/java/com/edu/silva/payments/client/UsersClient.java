package com.edu.silva.payments.client;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;

public interface UsersClient {

    /**
     * Busca perfis (username, e-mail, papéis, status) dos usuários informados.
     * Retorna um mapa por id; usuários inexistentes ficam fora do mapa.
     * Lança {@link com.edu.silva.payments.exceptions.PaymentExceptions.UsersClientException}
     * quando o serviço não está configurado ou falha.
     */
    Map<UUID, UserProfile> findProfiles(Collection<UUID> userIds);
}
