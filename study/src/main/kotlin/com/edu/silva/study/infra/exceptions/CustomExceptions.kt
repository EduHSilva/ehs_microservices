package com.edu.silva.study.infra.exceptions

class EntityNotFoundException(entityName: String, id: Any?) :
    RuntimeException("$entityName não encontrado: $id")

class InvalidRequestException(message: String) : RuntimeException(message)

class ConflictException(message: String) : RuntimeException(message)

class PlanLimitExceededException(
    val feature: String,
    val limit: Int,
    val current: Int?,
    message: String
) : RuntimeException(message)

class UpstreamUnavailableException(message: String = "Serviço de pagamentos indisponível") :
    RuntimeException(message)

class UpstreamGatewayException(message: String = "Falha ao criar cobrança no provedor de pagamentos") :
    RuntimeException(message)
