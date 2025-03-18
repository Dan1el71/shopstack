package com.shopstack.swagger;

/**
 * Status codes displayed in the swagger UI.
 */
public class SwaggerHttpStatus {

    /**
     * Private constructor to now allow instantiation.
     */
    private SwaggerHttpStatus() {

    }

    /**
     * Status code for OK.
     */
    public static final String OK = "200";

    /**
     * Status code for created.
     */
    public static final String CREATED = "201";

    /**
     * Status code for no content.
     */
    public static final String NO_CONTENT = "204";

    /**
     * Status code for bad request.
     */
    public static final String BAD_REQUEST = "400";

    /**
     * Status code for unauthorized.
     */
    public static final String UNAUTHORIZED = "401";

    /**
     * Status code for forbidden.
     */
    public static final String FORBIDDEN = "403";

    /**
     * Status code for not found.
     */
    public static final String NOT_FOUND = "404";

    /**
     * Status code for unprocessable entity.
     */
    public static final String UNPROCESSABLE_ENTITY = "422";

    /**
     * Status code for conflict.
     */
    public static final String CONFLICT = "409";

    /**
     * Status code for internal server error.
     */
    public static final String INTERNAL_SERVER_ERROR = "500";
}
