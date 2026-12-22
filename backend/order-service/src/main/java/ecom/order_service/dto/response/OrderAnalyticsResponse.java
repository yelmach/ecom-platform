package ecom.order_service.dto.response;

import java.math.BigDecimal;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonInclude;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record OrderAnalyticsResponse(long deliveredOrderCount, BigDecimal totalSpent,
        List<ProductRanking> topProducts, List<CategoryRanking> topCategories,
        BigDecimal revenue, Long unitsSold, List<SellerProductRanking> bestSellingProducts) {

    public record ProductRanking(String productId, String productName, long unitsPurchased, BigDecimal totalSpent) {
    }

    public record SellerProductRanking(String productId, String productName, long unitsSold, BigDecimal revenue) {
    }

    public record CategoryRanking(String category, long unitsPurchased) {
    }
}
