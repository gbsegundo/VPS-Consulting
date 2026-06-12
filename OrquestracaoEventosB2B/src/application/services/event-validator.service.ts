import { EventType } from '../../domain/enums/index.js';
import { validateBusinessRules } from '../../domain/schemas/event.schema.js';
import { ValidationError } from '../../domain/errors/index.js';
import { CreateEventInput } from '../../domain/entities/event.js';

export interface ValidationResult {
  valid: boolean;
  errors: string[];
}

export class EventValidator {
  validate(input: CreateEventInput): ValidationResult {
    const errors: string[] = [];

    if (!input.externalId?.trim()) {
      errors.push('externalId é obrigatório');
    }

    if (!input.partnerId?.trim()) {
      errors.push('partnerId é obrigatório');
    }

    if (!Object.values(EventType).includes(input.type)) {
      errors.push(`Tipo de evento inválido: ${input.type}`);
    }

    if (!input.payload || typeof input.payload !== 'object') {
      errors.push('payload deve ser um objeto JSON válido');
    } else if (Object.keys(input.payload).length === 0) {
      errors.push('payload não pode ser vazio');
    }

    if (input.timestamp) {
      const date = new Date(input.timestamp);
      if (isNaN(date.getTime())) {
        errors.push('timestamp deve ser uma data ISO 8601 válida');
      } else if (date > new Date()) {
        errors.push('timestamp não pode ser no futuro');
      }
    }

    if (errors.length === 0 && input.type && input.payload) {
      const businessError = validateBusinessRules(input.type, input.payload);
      if (businessError) {
        errors.push(businessError);
      }
    }

    return { valid: errors.length === 0, errors };
  }

  assertValid(input: CreateEventInput): void {
    const result = this.validate(input);
    if (!result.valid) {
      throw new ValidationError('Validação do evento falhou', result.errors);
    }
  }
}
