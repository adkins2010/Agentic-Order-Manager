package com.openclaw.oms;

import com.openclaw.model.Order;
import com.openclaw.repository.OrderRepository;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.GetMapping;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

@Controller
public class OmsDashboardController {

    private final OrderRepository orderRepository;

    public OmsDashboardController(OrderRepository orderRepository) {
        this.orderRepository = orderRepository;
    }

    @GetMapping({"/", "/dashboard"})
    public String dashboard(Model model) {
        var orders = orderRepository.findAllByOrderByCreatedAtDesc();

        Map<Order.OrderStatus, Long> statusCounts = new EnumMap<>(Order.OrderStatus.class);
        Arrays.stream(Order.OrderStatus.values())
                .forEach(status -> statusCounts.put(status, countByStatus(orders, status)));

        BigDecimal revenue = orders.stream()
                .map(Order::getTotalUah)
                .filter(Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        Map<String, Long> sourceCounts = new LinkedHashMap<>();
        sourceCounts.put("TELEGRAM", orders.stream().filter(order -> "TELEGRAM".equalsIgnoreCase(order.getSource())).count());
        sourceCounts.put("WHATSAPP", orders.stream().filter(order -> "WHATSAPP".equalsIgnoreCase(order.getSource())).count());

        model.addAttribute("orders", orders);
        model.addAttribute("statuses", Order.OrderStatus.values());
        model.addAttribute("statusCounts", statusCounts);
        model.addAttribute("sourceCounts", sourceCounts);
        model.addAttribute("totalOrders", orders.size());
        model.addAttribute("revenue", revenue);
        model.addAttribute("averageOrderValue",
                orders.isEmpty() ? BigDecimal.ZERO : revenue.divide(BigDecimal.valueOf(orders.size()), 2, java.math.RoundingMode.HALF_UP));

        return "dashboard";
    }

    @PostMapping("/dashboard/orders/{id}/status")
    public String updateStatus(@PathVariable Long id, @RequestParam Order.OrderStatus status) {
        orderRepository.findById(id).ifPresent(order -> {
            order.setStatus(status);
            orderRepository.save(order);
        });
        return "redirect:/dashboard";
    }

    private long countByStatus(java.util.List<Order> orders, Order.OrderStatus status) {
        return orders.stream().filter(order -> order.getStatus() == status).count();
    }
}
