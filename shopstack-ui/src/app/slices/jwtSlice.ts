import { createSlice, PayloadAction } from '@reduxjs/toolkit'
import type { RootState } from '../../store/store'

export interface JwtState {
    token: string
    /**
     * Whether the startup refresh against the HttpOnly cookie has finished.
     * The access token itself lives only in memory and is never persisted.
     */
    ready: boolean
}

const initialState: JwtState = {
    token: "",
    ready: false
}

export const jwtSlice = createSlice({
    name: 'jwt',
    initialState,
    reducers: {
        updateJwt: (state, action: PayloadAction<string>) => {
            state.token = action.payload;
        },
        clearTokens: (state) => {
            state.token = "";
        },
        markAuthReady: (state) => {
            state.ready = true;
        }
    }
})

export const { updateJwt, clearTokens, markAuthReady } = jwtSlice.actions

export const selectJwt = (state: RootState) => state.jwt;

export default jwtSlice.reducer;
