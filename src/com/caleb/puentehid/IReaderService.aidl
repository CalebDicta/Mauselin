package com.caleb.puentehid;

/**
 * Lector que corre como proceso shell de Shizuku (UserService).
 * Mauselin (app) lo arranca de verdad con bindUserService;
 * en la 2.0 nadie lo arrancaba y por eso no mandaba nada.
 */
interface IReaderService {
    void startReader() = 1;
    void stopReader() = 2;
    String status() = 3;
    void destroy() = 16777114;
}
