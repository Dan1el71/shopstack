package com.shopstack.services.interfaces;

import com.shopstack.model.dto.CreateReturnRequestDTO;
import com.shopstack.model.dto.OrderReturnDTO;
import com.shopstack.model.dto.PaginatedDTO;

/**
 * Customer returns and refunds.
 */
public interface OrderReturnService {

    /**
     * Opens a return request for a paid order.
     *
     * @param request requested lines and reason.
     * @return the created return.
     */
    OrderReturnDTO createReturn(CreateReturnRequestDTO request);

    /**
     * Returns the authenticated customer's requests.
     *
     * @param page page number.
     * @param size page size.
     * @return paginated returns.
     */
    PaginatedDTO<OrderReturnDTO> getMyReturns(int page, int size);

    /**
     * Returns requests that contain the seller's products.
     *
     * @param page page number.
     * @param size page size.
     * @return paginated returns.
     */
    PaginatedDTO<OrderReturnDTO> getSellerReturns(int page, int size);

    /**
     * Returns every request. Administrator only.
     *
     * @param page page number.
     * @param size page size.
     * @return paginated returns.
     */
    PaginatedDTO<OrderReturnDTO> getAllReturns(int page, int size);

    /**
     * Returns one request if the caller may see it.
     *
     * @param returnId return id.
     * @return return details.
     */
    OrderReturnDTO getReturn(Long returnId);

    /**
     * Approves a request, restores stock and enqueues the refund.
     *
     * @param returnId return id.
     * @return updated return.
     */
    OrderReturnDTO approve(Long returnId);

    /**
     * Rejects a pending request without restoring stock.
     *
     * @param returnId return id.
     * @return updated return.
     */
    OrderReturnDTO reject(Long returnId);

    /**
     * Applies a refund result delivered by the payment service.
     *
     * @param returnId return id.
     * @param succeeded whether Stripe confirmed the refund.
     * @param error failure detail.
     */
    void applyRefundResult(Long returnId, boolean succeeded, String error);
}
