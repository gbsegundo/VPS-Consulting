package com.vps.gestaopedidos.service;

import com.vps.gestaopedidos.domain.enums.OrderStatus;
import com.vps.gestaopedidos.domain.model.Order;
import com.vps.gestaopedidos.dto.request.CreateOrderRequest;
import com.vps.gestaopedidos.dto.response.OrderResponse;
import com.vps.gestaopedidos.exception.BusinessException;
import com.vps.gestaopedidos.exception.InsufficientCreditException;
import com.vps.gestaopedidos.exception.InvalidOrderStatusTransitionException;
import com.vps.gestaopedidos.exception.ResourceNotFoundException;
import com.vps.gestaopedidos.mapper.OrderMapper;
import com.vps.gestaopedidos.notification.OrderNotificationPublisher;
import com.vps.gestaopedidos.repository.OrderRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OrderServiceTest {

    private static final UUID PARTNER_ID = UUID.fromString("11111111-1111-1111-1111-111111111111");

    @Mock
    private OrderRepository orderRepository;

    @Mock
    private PartnerCreditService partnerCreditService;

    @Mock
    private OrderStatusTransitionValidator statusValidator;

    @Mock
    private OrderNotificationPublisher notificationPublisher;

    @Mock
    private OrderMapper orderMapper;

    @InjectMocks
    private OrderService orderService;

    private CreateOrderRequest validRequest;

    @BeforeEach
    void setUp() {
        validRequest = new CreateOrderRequest(
                PARTNER_ID,
                List.of(new CreateOrderRequest.OrderItemRequest("Produto A", 2, new BigDecimal("100.00")))
        );
    }

    @Test
    @DisplayName("Deve criar pedido quando parceiro possui crédito")
    void shouldCreateOrderWhenCreditIsAvailable() {
        Order savedOrder = buildOrder(OrderStatus.PENDENTE);
        OrderResponse expectedResponse = new OrderResponse(
                savedOrder.getId(), PARTNER_ID, List.of(), new BigDecimal("200.00"),
                OrderStatus.PENDENTE, savedOrder.getCreatedAt(), savedOrder.getUpdatedAt());

        when(orderRepository.save(any(Order.class))).thenReturn(savedOrder);
        when(orderMapper.toResponse(savedOrder)).thenReturn(expectedResponse);

        OrderResponse result = orderService.createOrder(validRequest);

        assertThat(result.totalValue()).isEqualByComparingTo("200.00");
        verify(partnerCreditService).validateAvailableCredit(PARTNER_ID, new BigDecimal("200.00"));
        verify(notificationPublisher).publish(any());
    }

    @Test
    @DisplayName("Deve falhar ao criar pedido sem crédito suficiente")
    void shouldFailWhenInsufficientCredit() {
        doThrow(new InsufficientCreditException("Sem crédito"))
                .when(partnerCreditService).validateAvailableCredit(any(), any());

        assertThatThrownBy(() -> orderService.createOrder(validRequest))
                .isInstanceOf(InsufficientCreditException.class);

        verify(orderRepository, never()).save(any());
    }

    @Test
    @DisplayName("Deve debitar crédito ao aprovar pedido")
    void shouldDebitCreditOnApproval() {
        UUID orderId = UUID.randomUUID();
        Order order = buildOrder(OrderStatus.PENDENTE);
        order.setId(orderId);

        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));
        when(orderRepository.save(order)).thenReturn(order);
        when(orderMapper.toResponse(order)).thenReturn(
                new OrderResponse(orderId, PARTNER_ID, List.of(), order.getTotalValue(),
                        OrderStatus.APROVADO, order.getCreatedAt(), order.getUpdatedAt()));

        orderService.updateStatus(orderId, OrderStatus.APROVADO);

        verify(partnerCreditService).debitCredit(PARTNER_ID, new BigDecimal("200.00"));
        verify(statusValidator).validate(OrderStatus.PENDENTE, OrderStatus.APROVADO);
    }

    @Test
    @DisplayName("Deve restaurar crédito ao cancelar pedido aprovado")
    void shouldRestoreCreditOnCancelApprovedOrder() {
        UUID orderId = UUID.randomUUID();
        Order order = buildOrder(OrderStatus.APROVADO);
        order.setId(orderId);

        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));
        when(orderRepository.save(order)).thenReturn(order);
        when(statusValidator.isCreditDebitedStatus(OrderStatus.APROVADO)).thenReturn(true);
        when(orderMapper.toResponse(order)).thenReturn(
                new OrderResponse(orderId, PARTNER_ID, List.of(), order.getTotalValue(),
                        OrderStatus.CANCELADO, order.getCreatedAt(), order.getUpdatedAt()));

        orderService.cancelOrder(orderId);

        verify(partnerCreditService).restoreCredit(PARTNER_ID, new BigDecimal("200.00"));
    }

    @Test
    @DisplayName("Deve consultar pedidos por status")
    void shouldFindOrdersByStatus() {
        Order order = buildOrder(OrderStatus.PENDENTE);
        when(orderRepository.findByStatusWithItems(OrderStatus.PENDENTE)).thenReturn(List.of(order));
        when(orderMapper.toResponseList(List.of(order))).thenReturn(List.of(
                new OrderResponse(order.getId(), PARTNER_ID, List.of(), order.getTotalValue(),
                        OrderStatus.PENDENTE, order.getCreatedAt(), order.getUpdatedAt())));

        List<OrderResponse> result = orderService.findByStatus(OrderStatus.PENDENTE);

        assertThat(result).hasSize(1);
    }

    @Test
    @DisplayName("Deve consultar pedidos por período válido")
    void shouldFindOrdersByPeriod() {
        Instant start = Instant.parse("2025-01-01T00:00:00Z");
        Instant end = Instant.parse("2025-12-31T23:59:59Z");
        Order order = buildOrder(OrderStatus.PENDENTE);

        when(orderRepository.findByCreatedAtBetweenWithItems(start, end)).thenReturn(List.of(order));
        when(orderMapper.toResponseList(List.of(order))).thenReturn(List.of(
                new OrderResponse(order.getId(), PARTNER_ID, List.of(), order.getTotalValue(),
                        OrderStatus.PENDENTE, order.getCreatedAt(), order.getUpdatedAt())));

        List<OrderResponse> result = orderService.findByPeriod(start, end);

        assertThat(result).hasSize(1);
    }

    @Test
    @DisplayName("Deve consultar pedidos quando início e fim do período são iguais")
    void shouldFindOrdersWhenPeriodStartEqualsEnd() {
        Instant sameInstant = Instant.parse("2025-06-01T12:00:00Z");
        Order order = buildOrder(OrderStatus.PENDENTE);

        when(orderRepository.findByCreatedAtBetweenWithItems(sameInstant, sameInstant)).thenReturn(List.of(order));
        when(orderMapper.toResponseList(List.of(order))).thenReturn(List.of(
                new OrderResponse(order.getId(), PARTNER_ID, List.of(), order.getTotalValue(),
                        OrderStatus.PENDENTE, order.getCreatedAt(), order.getUpdatedAt())));

        List<OrderResponse> result = orderService.findByPeriod(sameInstant, sameInstant);

        assertThat(result).hasSize(1);
    }

    @Test
    @DisplayName("Deve cancelar pedido pendente sem restaurar crédito")
    void shouldCancelPendingOrderWithoutRestoringCredit() {
        UUID orderId = UUID.randomUUID();
        Order order = buildOrder(OrderStatus.PENDENTE);
        order.setId(orderId);

        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));
        when(orderRepository.save(order)).thenReturn(order);
        when(statusValidator.isCreditDebitedStatus(OrderStatus.PENDENTE)).thenReturn(false);
        when(orderMapper.toResponse(order)).thenReturn(
                new OrderResponse(orderId, PARTNER_ID, List.of(), order.getTotalValue(),
                        OrderStatus.CANCELADO, order.getCreatedAt(), order.getUpdatedAt()));

        orderService.cancelOrder(orderId);

        verify(partnerCreditService, never()).restoreCredit(any(), any());
    }

    @Test
    @DisplayName("Deve atualizar status sem debitar crédito quando não for aprovação inicial")
    void shouldUpdateStatusWithoutDebitWhenNotInitialApproval() {
        UUID orderId = UUID.randomUUID();
        Order order = buildOrder(OrderStatus.APROVADO);
        order.setId(orderId);

        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));
        when(orderRepository.save(order)).thenReturn(order);
        when(orderMapper.toResponse(order)).thenReturn(
                new OrderResponse(orderId, PARTNER_ID, List.of(), order.getTotalValue(),
                        OrderStatus.EM_PROCESSAMENTO, order.getCreatedAt(), order.getUpdatedAt()));

        orderService.updateStatus(orderId, OrderStatus.EM_PROCESSAMENTO);

        verify(partnerCreditService, never()).debitCredit(any(), any());
    }

    @Test
    @DisplayName("Não deve debitar crédito ao tentar aprovar pedido que não está pendente")
    void shouldNotDebitWhenApprovingNonPendingOrder() {
        UUID orderId = UUID.randomUUID();
        Order order = buildOrder(OrderStatus.EM_PROCESSAMENTO);
        order.setId(orderId);

        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));
        when(orderRepository.save(order)).thenReturn(order);
        when(orderMapper.toResponse(order)).thenReturn(
                new OrderResponse(orderId, PARTNER_ID, List.of(), order.getTotalValue(),
                        OrderStatus.APROVADO, order.getCreatedAt(), order.getUpdatedAt()));

        orderService.updateStatus(orderId, OrderStatus.APROVADO);

        verify(partnerCreditService, never()).debitCredit(any(), any());
    }

    @Test
    @DisplayName("Deve criar pedido com múltiplos itens")
    void shouldCreateOrderWithMultipleItems() {
        CreateOrderRequest request = new CreateOrderRequest(
                PARTNER_ID,
                List.of(
                        new CreateOrderRequest.OrderItemRequest("Produto A", 2, new BigDecimal("100.00")),
                        new CreateOrderRequest.OrderItemRequest("Produto B", 1, new BigDecimal("50.00"))
                )
        );

        Order savedOrder = buildOrder(OrderStatus.PENDENTE);
        when(orderRepository.save(any(Order.class))).thenReturn(savedOrder);
        when(orderMapper.toResponse(savedOrder)).thenReturn(
                new OrderResponse(savedOrder.getId(), PARTNER_ID, List.of(), new BigDecimal("250.00"),
                        OrderStatus.PENDENTE, savedOrder.getCreatedAt(), savedOrder.getUpdatedAt()));

        OrderResponse result = orderService.createOrder(request);

        assertThat(result.totalValue()).isEqualByComparingTo("250.00");
    }

    @Test
    @DisplayName("Deve falhar ao atualizar status de pedido inexistente")
    void shouldFailUpdateStatusWhenOrderNotFound() {
        UUID orderId = UUID.randomUUID();
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> orderService.updateStatus(orderId, OrderStatus.APROVADO))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    @DisplayName("Deve falhar ao cancelar pedido inexistente")
    void shouldFailCancelWhenOrderNotFound() {
        UUID orderId = UUID.randomUUID();
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> orderService.cancelOrder(orderId))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    @DisplayName("Deve consultar pedido por ID")
    void shouldFindOrderById() {
        UUID orderId = UUID.randomUUID();
        Order order = buildOrder(OrderStatus.PENDENTE);
        order.setId(orderId);

        when(orderRepository.findByIdWithItems(orderId)).thenReturn(Optional.of(order));
        when(orderMapper.toResponse(order)).thenReturn(
                new OrderResponse(orderId, PARTNER_ID, List.of(), order.getTotalValue(),
                        OrderStatus.PENDENTE, order.getCreatedAt(), order.getUpdatedAt()));

        OrderResponse result = orderService.findById(orderId);

        assertThat(result.id()).isEqualTo(orderId);
    }

    @Test
    @DisplayName("Deve falhar ao consultar pedido inexistente")
    void shouldFailWhenOrderNotFound() {
        UUID orderId = UUID.randomUUID();
        when(orderRepository.findByIdWithItems(orderId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> orderService.findById(orderId))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    @DisplayName("Deve rejeitar período inválido na consulta")
    void shouldRejectInvalidPeriod() {
        Instant start = Instant.parse("2025-12-31T00:00:00Z");
        Instant end = Instant.parse("2025-01-01T00:00:00Z");

        assertThatThrownBy(() -> orderService.findByPeriod(start, end))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    @DisplayName("Deve rejeitar cancelamento de pedido já cancelado")
    void shouldRejectCancelAlreadyCancelled() {
        UUID orderId = UUID.randomUUID();
        Order order = buildOrder(OrderStatus.CANCELADO);
        order.setId(orderId);

        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));

        assertThatThrownBy(() -> orderService.cancelOrder(orderId))
                .isInstanceOf(InvalidOrderStatusTransitionException.class);
    }

    @Test
    @DisplayName("Deve rejeitar cancelamento de pedido entregue")
    void shouldRejectCancelDeliveredOrder() {
        UUID orderId = UUID.randomUUID();
        Order order = buildOrder(OrderStatus.ENTREGUE);
        order.setId(orderId);

        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));

        assertThatThrownBy(() -> orderService.cancelOrder(orderId))
                .isInstanceOf(InvalidOrderStatusTransitionException.class);
    }

    private Order buildOrder(OrderStatus status) {
        Order order = new Order();
        order.setId(UUID.randomUUID());
        order.setPartnerId(PARTNER_ID);
        order.setTotalValue(new BigDecimal("200.00"));
        order.setStatus(status);
        return order;
    }
}
