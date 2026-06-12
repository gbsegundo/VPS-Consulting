package com.vps.gestaopedidos.service;

import com.vps.gestaopedidos.domain.enums.OrderStatus;
import com.vps.gestaopedidos.domain.model.Order;
import com.vps.gestaopedidos.domain.model.OrderItem;
import com.vps.gestaopedidos.dto.request.CreateOrderRequest;
import com.vps.gestaopedidos.dto.response.OrderResponse;
import com.vps.gestaopedidos.exception.BusinessException;
import com.vps.gestaopedidos.exception.InvalidOrderStatusTransitionException;
import com.vps.gestaopedidos.exception.ResourceNotFoundException;
import com.vps.gestaopedidos.mapper.OrderMapper;
import com.vps.gestaopedidos.notification.OrderNotificationPublisher;
import com.vps.gestaopedidos.notification.OrderStatusChangedEvent;
import com.vps.gestaopedidos.repository.OrderRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
public class OrderService {

    private static final Logger log = LoggerFactory.getLogger(OrderService.class);

    private final OrderRepository orderRepository;
    private final PartnerCreditService partnerCreditService;
    private final OrderStatusTransitionValidator statusValidator;
    private final OrderNotificationPublisher notificationPublisher;
    private final OrderMapper orderMapper;

    public OrderService(
            OrderRepository orderRepository,
            PartnerCreditService partnerCreditService,
            OrderStatusTransitionValidator statusValidator,
            OrderNotificationPublisher notificationPublisher,
            OrderMapper orderMapper) {
        this.orderRepository = orderRepository;
        this.partnerCreditService = partnerCreditService;
        this.statusValidator = statusValidator;
        this.notificationPublisher = notificationPublisher;
        this.orderMapper = orderMapper;
    }

    @Transactional
    public OrderResponse createOrder(CreateOrderRequest request) {
        BigDecimal totalValue = calculateTotal(request);

        partnerCreditService.validateAvailableCredit(request.partnerId(), totalValue);

        Order order = new Order();
        order.setPartnerId(request.partnerId());
        order.setTotalValue(totalValue);
        order.setStatus(OrderStatus.PENDENTE);

        request.items().forEach(itemRequest -> {
            OrderItem item = new OrderItem();
            item.setProduct(itemRequest.product());
            item.setQuantity(itemRequest.quantity());
            item.setUnitPrice(itemRequest.unitPrice());
            order.addItem(item);
        });

        Order saved = orderRepository.save(order);
        log.info("Pedido criado - id: {}, parceiro: {}, valor: {}", saved.getId(), saved.getPartnerId(), totalValue);

        publishStatusChange(saved, null, OrderStatus.PENDENTE);
        return orderMapper.toResponse(saved);
    }

    @Transactional(readOnly = true)
    public OrderResponse findById(UUID id) {
        Order order = orderRepository.findByIdWithItems(id)
                .orElseThrow(() -> new ResourceNotFoundException("Pedido não encontrado: " + id));
        return orderMapper.toResponse(order);
    }

    @Transactional(readOnly = true)
    public List<OrderResponse> findByStatus(OrderStatus status) {
        return orderMapper.toResponseList(orderRepository.findByStatusWithItems(status));
    }

    @Transactional(readOnly = true)
    public List<OrderResponse> findByPeriod(Instant startDate, Instant endDate) {
        if (startDate.isAfter(endDate)) {
            throw new BusinessException("Data inicial deve ser anterior ou igual à data final");
        }
        return orderMapper.toResponseList(orderRepository.findByCreatedAtBetweenWithItems(startDate, endDate));
    }

    @Transactional
    public OrderResponse updateStatus(UUID orderId, OrderStatus newStatus) {
        Order order = orderRepository.findByIdForUpdate(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Pedido não encontrado: " + orderId));

        OrderStatus previousStatus = order.getStatus();
        statusValidator.validate(previousStatus, newStatus);

        if (newStatus == OrderStatus.APROVADO && previousStatus == OrderStatus.PENDENTE) {
            partnerCreditService.debitCredit(order.getPartnerId(), order.getTotalValue());
        }

        order.setStatus(newStatus);
        Order saved = orderRepository.save(order);

        log.info("Status atualizado - pedido: {}, {} -> {}", orderId, previousStatus, newStatus);
        publishStatusChange(saved, previousStatus, newStatus);

        return orderMapper.toResponse(saved);
    }

    @Transactional
    public OrderResponse cancelOrder(UUID orderId) {
        Order order = orderRepository.findByIdForUpdate(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Pedido não encontrado: " + orderId));

        OrderStatus previousStatus = order.getStatus();

        if (previousStatus == OrderStatus.CANCELADO) {
            throw new InvalidOrderStatusTransitionException("Pedido já está cancelado");
        }
        if (previousStatus == OrderStatus.ENTREGUE) {
            throw new InvalidOrderStatusTransitionException("Pedido entregue não pode ser cancelado");
        }

        statusValidator.validate(previousStatus, OrderStatus.CANCELADO);

        if (statusValidator.isCreditDebitedStatus(previousStatus)) {
            partnerCreditService.restoreCredit(order.getPartnerId(), order.getTotalValue());
        }

        order.setStatus(OrderStatus.CANCELADO);
        Order saved = orderRepository.save(order);

        log.info("Pedido cancelado - id: {}, status anterior: {}", orderId, previousStatus);
        publishStatusChange(saved, previousStatus, OrderStatus.CANCELADO);

        return orderMapper.toResponse(saved);
    }

    private BigDecimal calculateTotal(CreateOrderRequest request) {
        return request.items().stream()
                .map(item -> item.unitPrice().multiply(BigDecimal.valueOf(item.quantity())))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private void publishStatusChange(Order order, OrderStatus previousStatus, OrderStatus newStatus) {
        MDC.put("orderId", order.getId().toString());
        MDC.put("partnerId", order.getPartnerId().toString());
        try {
            notificationPublisher.publish(new OrderStatusChangedEvent(
                    order.getId(),
                    order.getPartnerId(),
                    previousStatus,
                    newStatus,
                    order.getTotalValue(),
                    Instant.now()));
        } finally {
            MDC.remove("orderId");
            MDC.remove("partnerId");
        }
    }
}
