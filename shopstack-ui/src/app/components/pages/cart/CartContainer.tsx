import * as React from 'react';
import { Box, Container, Typography, Paper, Button, Divider, Checkbox, FormControlLabel, Pagination, TextField, CircularProgress, Alert } from '@mui/material';
import { useNavigate } from 'react-router-dom';
import ShoppingCartIcon from '@mui/icons-material/ShoppingCart';
import CreditCardIcon from '@mui/icons-material/CreditCard';

import Header from '../../Header';
import Copyright from '../../footer/Copyright';
import CartItemCard from './CartItemCard';
import { getCartItems } from '../../../api/CartItemsRequest';
import { createOrder } from '../../../api/OrderRequest';
import { quotePromotion, PromotionQuote } from '../../../api/PromotionRequest';
import { processPayment } from '../../../api/PaymentRequest';
import { waitForPaymentConfirmation } from '../../../utils/PaymentConfirmation';
import { useAppSelector } from '../../../hooks';
import { getTranslation } from '../../../../i18n/i18n';
import { formatCurrency } from '../../../utils/Currency';
import { STRIPE_PUBLISHABLE_KEY } from '../../../../env-config.ts';
import { PaginatedDTO } from '../../../../types/PaginatedDTO';

export interface CartItem {
  id: number;
  productId: number;
  name: string;
  price: string;
  quantity: number;
}

/**
 * Storefront guard for the minimum checkout total, in euro. The API is the
 * authority for the amount actually charged; this value only drives the UI.
 */
const MIN_ORDER_TOTAL = 0.5;

const CartContainer = () => {
  const jwt = useAppSelector(state => state.jwt);
  const username = useAppSelector(state => state.username.sub);
  const lang = useAppSelector(state => state.lang.lang);
  const navigate = useNavigate();

  const minimumOrderMessage = () =>
    getTranslation(lang, "minimum_order_amount")
      .replace("{{amount}}", formatCurrency(MIN_ORDER_TOTAL));

  // Stripe instance and Elements
  const stripePromise = React.useMemo(() => {
    const stripe = (window as any).Stripe;
    if (stripe) {
      return Promise.resolve(stripe(STRIPE_PUBLISHABLE_KEY));
    }
    return Promise.reject(new Error('Stripe not loaded'));
  }, []);

  const [stripe, setStripe] = React.useState<any>(null);
  const [elements, setElements] = React.useState<any>(null);
  const [cardElement, setCardElement] = React.useState<any>(null);
  const isMountedRef = React.useRef(false);

  // Initialize Stripe Elements
  React.useEffect(() => {
    stripePromise.then((stripeInstance) => {
      setStripe(stripeInstance);
      const elementsInstance = stripeInstance.elements();
      setElements(elementsInstance);
      
      const cardElementInstance = elementsInstance.create('card', {
        style: {
          base: {
            fontSize: '16px',
            color: '#424242',
            '::placeholder': {
              color: '#aaa',
            },
          },
          invalid: {
            color: '#d32f2f',
          },
        },
      });
      setCardElement(cardElementInstance);
    }).catch(err => console.error('Stripe initialization error:', err));
  }, [stripePromise]);

  // Mount CardElement when it's created
  React.useEffect(() => {
    if (cardElement && !isMountedRef.current) {
      const cardElementContainer = document.getElementById('card-element');
      if (cardElementContainer) {
        // Clear any existing Stripe elements first
        cardElementContainer.innerHTML = '';
        
        // Use a small timeout to ensure DOM is ready
        const timeout = setTimeout(() => {
          try {
            cardElement.mount('#card-element');
            isMountedRef.current = true;
            console.log('CardElement mounted successfully');
          } catch (err) {
            console.error('Failed to mount CardElement:', err);
            isMountedRef.current = false;
          }
        }, 100);
        
        return () => clearTimeout(timeout);
      }
    }
  }, [cardElement]);

  const [pagination, setPagination] = React.useState<PaginatedDTO<CartItem>>({
    data: [],
    currentPage: 0,
    totalPages: 0,
    totalItems: 0,
    totalPrice: 0,
    pageSize: 5,
    hasNext: false,
    hasPrevious: false,
  });

  const [total, setTotal] = React.useState<number>(0);
  const [couponCode, setCouponCode] = React.useState<string>('');
  const [appliedPromotion, setAppliedPromotion] = React.useState<PromotionQuote | null>(null);
  const [couponError, setCouponError] = React.useState<string | null>(null);
  const [applyingCoupon, setApplyingCoupon] = React.useState<boolean>(false);

  const [cardHolder, setCardHolder] = React.useState<string>('');

  const [isLoading, setIsLoading] = React.useState<boolean>(false);
  const [error, setError] = React.useState<string | null>(null);
  const [success, setSuccess] = React.useState<string | null>(null);
  const [paymentPending, setPaymentPending] = React.useState<boolean>(false);

  const payableTotal = appliedPromotion ? appliedPromotion.totalAmount : total;

  const handleApplyCoupon = async () => {
    const code = couponCode.trim();
    if (!code) {
      return;
    }
    setApplyingCoupon(true);
    setCouponError(null);
    try {
      const quote = await quotePromotion(code);
      if ((quote as PromotionQuote).discountAmount !== undefined) {
        const applied = quote as PromotionQuote;
        setAppliedPromotion(applied);
        setCouponCode(applied.code);
      } else {
        setAppliedPromotion(null);
        setCouponError(getTranslation(lang, "coupon_invalid"));
      }
    } catch (couponFailure) {
      console.error(couponFailure);
      setAppliedPromotion(null);
      setCouponError(getTranslation(lang, "coupon_invalid"));
    } finally {
      setApplyingCoupon(false);
    }
  };

  const handleCheckout = async () => {
    try {
      setIsLoading(true);
      setError(null);
      setSuccess(null);
      setPaymentPending(false);

      if (payableTotal < MIN_ORDER_TOTAL) {
        setError(minimumOrderMessage());
        setIsLoading(false);
        return;
      }

      // Validate cardholder name
      if (!cardHolder || !cardHolder.trim()) {
        setError(getTranslation(lang, "fill_card_details") || "Please enter cardholder name");
        setIsLoading(false);
        return;
      }

      if (!stripe || !elements || !cardElement) {
        setError("Payment form not ready. Please refresh the page and try again.");
        setIsLoading(false);
        console.error('Stripe not ready:', { stripe: !!stripe, elements: !!elements, cardElement: !!cardElement });
        return;
      }

      // Verify CardElement is mounted in DOM
      const cardElementContainer = document.getElementById('card-element');
      if (!cardElementContainer || cardElementContainer.children.length === 0) {
        setError("Payment form not fully loaded. Please wait a moment and try again.");
        setIsLoading(false);
        console.error('CardElement not mounted in DOM');
        return;
      }

      // Step 1: Create Stripe Payment Method using CardElement
      let stripePaymentMethodId = '';
      try {
        console.log('Creating payment method with cardElement:', cardElement);
        const { paymentMethod, error } = await stripe.createPaymentMethod({
          type: 'card',
          card: cardElement,
          billing_details: {
            name: cardHolder,
          },
        });

        if (error) {
          console.error('Payment method error:', error);
          setError(error.message || getTranslation(lang, "payment_method_creation_failed") || "Failed to create payment method");
          setIsLoading(false);
          return;
        }

        stripePaymentMethodId = paymentMethod.id;
      } catch (stripeError) {
        setError(getTranslation(lang, "stripe_error") || "Stripe error occurred");
        console.error('Stripe error:', stripeError);
        setIsLoading(false);
        return;
      }

      // Step 2: Create Order
      const orderResponse = await createOrder({
        promotionCode: appliedPromotion?.code,
      });

      if (!orderResponse.id) {
        if (appliedPromotion) {
          setCouponError(getTranslation(lang, "coupon_invalid"));
          setAppliedPromotion(null);
          setError(getTranslation(lang, "coupon_invalid"));
        } else {
          setError(getTranslation(lang, "order_creation_failed") || "Failed to create order");
        }
        setIsLoading(false);
        return;
      }

      const orderId = orderResponse.id;

      // Step 3: Process Payment with real Stripe Payment Method ID
      const paymentResponse = await processPayment(orderId, {
        orderId: orderId,
        amount: total,
        stripeToken: stripePaymentMethodId,
      });

      if (paymentResponse.status !== 200) {
        setError(getTranslation(lang, "payment_failed") || "Payment processing failed");
        setIsLoading(false);
        return;
      }

      // Step 4: HTTP 200 only means the payment request was accepted. Stripe
      // confirms asynchronously, so show a pending state and poll the order.
      setPaymentPending(true);
      const outcome = await waitForPaymentConfirmation(orderId);

      if (outcome === 'SUCCEEDED') {
        setPaymentPending(false);
        setSuccess(getTranslation(lang, "order_placed_successfully") || "Order placed successfully!");

        // Reset form only after Stripe confirms.
        setCardHolder('');
        setAppliedPromotion(null);
        setCouponCode('');
        setCouponError(null);
        if (cardElement) {
          cardElement.clear();
        }

        await fetchCartItems();
      } else if (outcome === 'FAILED') {
        setPaymentPending(false);
        setError(getTranslation(lang, "payment_failed") || "Payment processing failed");
      } else if (outcome === 'CANCELLED') {
        setPaymentPending(false);
        setError(getTranslation(lang, "order_cancelled") || "The payment was cancelled");
      } else {
        setPaymentPending(false);
        setError(getTranslation(lang, "payment_confirmation_timeout")
          || "The payment is still pending. Check your orders before trying again.");
      }
    } catch (err) {
      setError(getTranslation(lang, "checkout_error") || "An error occurred during checkout");
      console.error(err);
    } finally {
      setIsLoading(false);
    }
  };

  const fetchCartItems = async (page = 0) => {
    const items = await getCartItems(username, page, pagination.pageSize);
    setPagination(items);
  };

  React.useEffect(() => {
    fetchCartItems();
  }, [jwt.token, username, navigate]);

  React.useEffect(() => {
    setTotal(pagination.totalPrice);
  }, [pagination.data]);

  React.useEffect(() => {
    if (!appliedPromotion) {
      return;
    }
    const quotedBase = Number(appliedPromotion.subtotalAmount ?? 0)
      + Number(appliedPromotion.taxAmount ?? 0);
    if (Math.abs(total - quotedBase) > 0.005) {
      setAppliedPromotion(null);
      setCouponError(getTranslation(lang, "coupon_reapply"));
    }
  }, [total, appliedPromotion, lang]);

  // Cleanup mounted element on unmount
  React.useEffect(() => {
    return () => {
      isMountedRef.current = false;
    };
  }, []);

  return (
    <Box sx={{ minHeight: '100vh', display: 'flex', flexDirection: 'column', bgcolor: 'background.default' }}>
      <Header />
      <Container maxWidth="lg" sx={{ flex: 1, py: 4 }}>
        <Box sx={{ mb: 4 }}>
          <Typography variant="h4" fontWeight={700} sx={{ display: 'flex', alignItems: 'center', gap: 2, color: 'primary.main' }}>
            <ShoppingCartIcon fontSize="large" />
            {getTranslation(lang, "my_cart")}
          </Typography>
        </Box>

        <Box sx={{ display: 'flex', flexDirection: { xs: 'column', md: 'row' }, gap: 3 }}>
          {/* Cart Items */}
          <Paper elevation={0} sx={{ flex: { xs: 1, md: 2 }, borderRadius: 2, bgcolor: 'background.paper', overflow: 'hidden' }}>
            <Box sx={{ height: { xs: 'auto', md: '60vh' }, overflowY: 'auto', p: 3, display: 'flex', flexDirection: 'column', gap: 2 }}>
              {pagination.data.length > 0 ? (
                pagination.data.map(cartItem => (
                  <CartItemCard
                    key={cartItem.id}
                    id={cartItem.id}
                    productId={cartItem.productId}
                    title={cartItem.name}
                    price={cartItem.price}
                    quantity={cartItem.quantity}
                    onUpdate={async (id, newQuantity) => {
                      if (newQuantity <= 0) {
                        await fetchCartItems(pagination.currentPage);
                        return;
                      }

                      setPagination(prev => ({
                        ...prev,
                        data: prev.data.map(item => item.id === id ? { ...item, quantity: newQuantity } : item),
                        totalPrice: prev.data.reduce((acc, item) => {
                          if (item.id === id) {
                            return acc + Number.parseFloat(item.price) * newQuantity;
                          }
                          return acc + Number.parseFloat(item.price) * item.quantity;
                        }, 0),
                      }));
                    }}
                  />
                ))
              ) : (
                <Box sx={{ display: 'flex', flexDirection: 'column', alignItems: 'center', justifyContent: 'center', minHeight: '50vh', gap: 2 }}>
                  <Typography variant="h5" color="text.secondary" sx={{ fontWeight: 500 }}>
                    {getTranslation(lang, "cart_empty")}
                  </Typography>
                </Box>
              )}
            </Box>

            {pagination.totalPages > 1 && (
              <Box display="flex" justifyContent="center" mt={2} pb={2}>
                <Pagination
                  count={pagination.totalPages}
                  page={pagination.currentPage + 1}
                  onChange={(_e, value) => fetchCartItems(value - 1)}
                  color="primary"
                />
              </Box>
            )}
          </Paper>

          {/* Order Summary */}
          <Paper elevation={0} sx={{ flex: 1, borderRadius: 2, bgcolor: 'background.paper', p: 3, height: 'fit-content' }}>
            <Typography variant="h5" fontWeight={700} mb={3}>{getTranslation(lang, "order_summary")}</Typography>

            <Box sx={{ mb: 3 }}>
              <Box sx={{ display: 'flex', justifyContent: 'space-between', mb: 2 }}>
                <Typography>{getTranslation(lang, "products_price")}</Typography>
                <Typography fontWeight={600}>{formatCurrency(total)}</Typography>
              </Box>
              <Box sx={{ display: 'flex', justifyContent: 'space-between', mb: 2 }}>
                <Typography>{getTranslation(lang, "delivery_price")}</Typography>
                <Typography fontWeight={600}>{formatCurrency(0)}</Typography>
              </Box>
              <Box sx={{ display: 'flex', justifyContent: 'space-between', mb: 2 }}>
                <Typography>{getTranslation(lang, "discount")}</Typography>
                <Typography fontWeight={600} data-testid="cart-discount">
                  {formatCurrency(appliedPromotion ? appliedPromotion.discountAmount : 0)}
                </Typography>
              </Box>
              <Divider sx={{ my: 2 }} />
              <Box sx={{ display: 'flex', justifyContent: 'space-between' }}>
                <Typography variant="h6" fontWeight={700}>{getTranslation(lang, "total")}</Typography>
                <Typography variant="h6" fontWeight={700} color="primary.main" data-testid="cart-total">
                  {formatCurrency(payableTotal)}
                </Typography>
              </Box>
            </Box>

            
            <Box sx={{ display: 'flex', gap: 1, mb: 2, alignItems: 'flex-start' }}>
              <TextField
                fullWidth
                size="small"
                label={getTranslation(lang, "coupon_code")}
                value={couponCode}
                onChange={(event) => setCouponCode(event.target.value.toUpperCase())}
                inputProps={{ 'data-testid': 'coupon-code-input' }}
              />
              <Button
                variant="outlined"
                onClick={handleApplyCoupon}
                disabled={applyingCoupon || !couponCode.trim()}
                sx={{ minWidth: 96, height: 40, textTransform: 'none' }}
              >
                {applyingCoupon ? <CircularProgress size={20} /> : getTranslation(lang, "apply_coupon")}
              </Button>
            </Box>
            {couponError && <Alert severity="warning" sx={{ mb: 2 }}>{couponError}</Alert>}
            {appliedPromotion && (
              <Alert severity="success" sx={{ mb: 2 }} data-testid="coupon-applied">
                {getTranslation(lang, "coupon_applied").replace("{{code}}", appliedPromotion.code)}
                {' '}(-{formatCurrency(appliedPromotion.discountAmount)})
              </Alert>
            )}

            <Box sx={{ display: 'flex', flexDirection: 'column', gap: 2, mb: 3 }}>
              <Box sx={{ display: 'flex', alignItems: 'center', gap: 2, p: 2, border: 1, borderRadius: 1}}>
                <CreditCardIcon />
                <Typography fontWeight={600}>{getTranslation(lang, "card")}</Typography>
              </Box>

              <TextField
                fullWidth
                label={getTranslation(lang, "cardholder_name") || "Cardholder Name"}
                value={cardHolder}
                onChange={(e) => setCardHolder(e.target.value)}
                variant="outlined"
                size="small"
              />
              
              <Box
                id="card-element"
                sx={{
                  border: '1px solid',
                  borderColor: 'divider',
                  borderRadius: 1,
                  p: 2,
                  bgcolor: 'background.paper',
                  minHeight: '40px'
                }}
              />
            </Box>
            {payableTotal < MIN_ORDER_TOTAL && (
              <Alert severity="warning" sx={{ mb: 2 }}>
                {minimumOrderMessage()}
              </Alert>
            )}
            {paymentPending && (
              <Alert severity="info" sx={{ mb: 2 }} data-testid="payment-pending-alert">
                {getTranslation(lang, "payment_pending_confirmation")
                  || "Payment received. Waiting for Stripe confirmation…"}
              </Alert>
            )}
            {error && <Alert severity="error" sx={{ mb: 2 }}>{error}</Alert>}
            {success && <Alert severity="success" sx={{ mb: 2 }}>{success}</Alert>}
            <Button 
              variant="contained" 
              fullWidth 
              size="large" 
              sx={{ py: 1.5, fontSize: '1.1rem', fontWeight: 600, textTransform: 'none' }}
              onClick={handleCheckout}
              disabled={isLoading || pagination.data.length === 0 || payableTotal < MIN_ORDER_TOTAL}
            >
              {isLoading ? <CircularProgress size={24} sx={{ mr: 1 }} /> : null}
              {getTranslation(lang, "proceed_to_checkout")}
            </Button>
          </Paper>
        </Box>
      </Container>
      <Copyright />
    </Box>
  );
};

export default CartContainer;