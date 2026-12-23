package com.edu.silva.users.domain.dtos.responses;

import com.edu.silva.users.domain.entities.Worker;
import com.edu.silva.users.domain.enums.WorkerType;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.springframework.beans.BeanUtils;

import java.util.UUID;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class WorkerResponseDTO {
    private UUID id;
    private String name;
    private String email;
    private String phone;
    private String cpf;
    private WorkerType type;

    public WorkerResponseDTO(Worker worker) {
        BeanUtils.copyProperties(worker, this);
    }
}
