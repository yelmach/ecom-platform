package ecom.order_service.repository;

import static org.springframework.data.mongodb.core.query.Criteria.where;
import static org.springframework.data.mongodb.core.query.Query.query;

import java.time.Instant;
import java.util.Optional;

import org.bson.types.ObjectId;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoOperations;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Repository;

import ecom.order_service.model.Order;
import ecom.order_service.model.OrderStatus;
import ecom.order_service.model.OrderStatusEvent;
import lombok.RequiredArgsConstructor;

@Repository
@RequiredArgsConstructor
public class OrderStatusRepository {
    private static final String CANCELLATION_REQUESTED_BY = "cancellationRequestedBy";
    private static final String STATUS = "status";

    private final MongoOperations mongo;

    public Optional<Order> startCancellation(ObjectId orderId, String actorId) {
        var filter = query(where("id").is(orderId).and(STATUS).is(OrderStatus.IN_PROCESS)
                .and(CANCELLATION_REQUESTED_BY).isNull());
        var update = new Update().set(CANCELLATION_REQUESTED_BY, actorId);
        return Optional.ofNullable(
                mongo.findAndModify(filter, update, FindAndModifyOptions.options().returnNew(true),
                        Order.class));
    }

    public Optional<Order> changeStatus(ObjectId orederId, OrderStatus expected, OrderStatus target,
            String actorId, String cancellationRequester) {
        var filter = query(where("id").is(orederId).and(STATUS).is(expected)
                .and(CANCELLATION_REQUESTED_BY).is(cancellationRequester));
        Instant now = Instant.now();
        var update = new Update().set(STATUS, target).set("updatedAt", now)
                .push("statusHistory", new OrderStatusEvent(target, now, actorId));
        if (target == OrderStatus.CANCELLED) {
            update.unset(CANCELLATION_REQUESTED_BY);
        }
        return Optional.ofNullable(
                mongo.findAndModify(filter, update, FindAndModifyOptions.options().returnNew(true),
                        Order.class));
    }
}
