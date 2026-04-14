package com.example.sprian.poke;

import com.fasterxml.jackson.databind.JsonNode;
import retrofit2.Call;
import retrofit2.http.GET;
import retrofit2.http.Path;
import retrofit2.http.Query;

public interface PokeAPIs {
    @GET("pokemon/")
    Call<JsonNode> listPokemon(@Query("limit") int limit, @Query("offset") int offset);

    @GET("pokemon/{nameOrId}/")
    Call<JsonNode> getPokemon(@Path("nameOrId") String nameOrId);

    @GET("ability/{nameOrId}/")
    Call<JsonNode> getAbility(@Path("nameOrId") String nameOrId);

    @GET("pokemon-species/{nameOrId}/")
    Call<JsonNode> getPokemonSpecies(@Path("nameOrId") String nameOrId);

    @GET("type/{nameOrId}/")
    Call<JsonNode> getType(@Path("nameOrId") String nameOrId);
}

