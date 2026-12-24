package diet

import (
	"errors"
	"math"
	"net/http"
	"strings"
	"unicode/utf8"

	"health/helper"
	"health/schemas/diet"

	"github.com/gin-gonic/gin"
	"github.com/google/uuid"
	"github.com/nicksnyder/go-i18n/v2/i18n"
	"gorm.io/gorm"
)

const (
	foodNameMaxLength = 120
	foodMacroMaxValue = 9999.99
)

type SaveFoodRequest struct {
	Name     string  `json:"name"`
	Calories float64 `json:"calories"`
	Protein  float64 `json:"protein"`
	Carbs    float64 `json:"carbs"`
	Fat      float64 `json:"fat"`
	Fiber    float64 `json:"fiber"`
}

// validateFoodRequest devolve a chave de i18n do erro, ou string vazia se válido.
func validateFoodRequest(request SaveFoodRequest) string {
	name := strings.TrimSpace(request.Name)
	if name == "" || utf8.RuneCountInString(name) > foodNameMaxLength {
		return "invalidFoodName"
	}
	for _, value := range []float64{request.Calories, request.Protein, request.Carbs, request.Fat, request.Fiber} {
		if math.IsNaN(value) || math.IsInf(value, 0) || value < 0 || value > foodMacroMaxValue {
			return "invalidFoodValues"
		}
	}
	return ""
}

func roundFoodMacros(request *SaveFoodRequest) {
	values := []*float64{&request.Calories, &request.Protein, &request.Carbs, &request.Fat, &request.Fiber}
	for _, value := range values {
		*value = math.Round(*value*100) / 100
	}
}

func ownFood(callerID, id string) (*diet.Food, error) {
	food := &diet.Food{}
	err := db.Where("id = ? AND author_id = ?", id, callerID).First(food).Error
	return food, err
}

func ownFoodNameTaken(callerID, name string, exceptID uint) (bool, error) {
	query := db.Model(&diet.Food{}).Where("author_id = ? AND lower(name) = lower(?)", callerID, name)
	if exceptID != 0 {
		query = query.Where("id <> ?", exceptID)
	}
	var count int64
	if err := query.Count(&count).Error; err != nil {
		return false, err
	}
	return count > 0, nil
}

// CreateFoodHandler cria um alimento na biblioteca pessoal do usuário.
// @Summary Cria um alimento próprio
// @Description O alimento fica visível apenas para o usuário que o criou.
// @Tags Dieta
// @Accept json
// @Produce json
// @Param request body SaveFoodRequest true "Alimento (macros por 100 g)"
// @Success 200 {object} FoodResponse
// @Failure 400 {object} helper.ErrorResponse
// @Failure 401 {object} helper.ErrorResponse
// @Router /diet/meal/food [post]
func CreateFoodHandler(ctx *gin.Context) {
	getI18n, _ := ctx.Get("i18n")
	localizer := getI18n.(*i18n.Localizer)

	caller, exists := helper.GatewayCaller(ctx)
	if !exists {
		helper.SendErrorDefault(ctx, http.StatusUnauthorized, localizer)
		return
	}

	request := SaveFoodRequest{}
	if err := ctx.BindJSON(&request); err != nil {
		helper.SendError(ctx, http.StatusBadRequest, err.Error())
		return
	}
	if messageID := validateFoodRequest(request); messageID != "" {
		helper.SendError(ctx, http.StatusBadRequest, localizer.MustLocalize(&i18n.LocalizeConfig{MessageID: messageID}))
		return
	}
	request.Name = strings.TrimSpace(request.Name)
	roundFoodMacros(&request)

	taken, err := ownFoodNameTaken(caller.ID, request.Name, 0)
	if err != nil {
		helper.SendErrorDefault(ctx, http.StatusInternalServerError, localizer)
		return
	}
	if taken {
		helper.SendError(ctx, http.StatusBadRequest, localizer.MustLocalize(&i18n.LocalizeConfig{MessageID: "alreadyExists"}))
		return
	}

	authorID := caller.ID
	food := diet.Food{
		Code:     "user-" + uuid.NewString(),
		AuthorID: &authorID,
		Name:     request.Name,
		Calories: request.Calories,
		Protein:  request.Protein,
		Carbs:    request.Carbs,
		Fat:      request.Fat,
		Fiber:    request.Fiber,
	}
	if err := db.Create(&food).Error; err != nil {
		helper.SendErrorDefault(ctx, http.StatusInternalServerError, localizer)
		return
	}

	helper.SendSuccess(ctx, ConvertFoodsToResponse(&food))
}

// UpdateFoodHandler edita um alimento da biblioteca pessoal do usuário.
// @Summary Edita um alimento próprio
// @Description Apenas o autor edita o alimento; ele continua visível só para ele.
// @Tags Dieta
// @Accept json
// @Produce json
// @Param id query int true "ID do alimento"
// @Param request body SaveFoodRequest true "Alimento (macros por 100 g)"
// @Success 200 {object} FoodResponse
// @Failure 400 {object} helper.ErrorResponse
// @Failure 401 {object} helper.ErrorResponse
// @Failure 404 {object} helper.ErrorResponse
// @Router /diet/meal/food [put]
func UpdateFoodHandler(ctx *gin.Context) {
	id := ctx.Query("id")
	getI18n, _ := ctx.Get("i18n")
	localizer := getI18n.(*i18n.Localizer)

	if id == "" {
		helper.SendError(ctx, http.StatusBadRequest, helper.ErrParamIsRequired("id", "query param").Error())
		return
	}

	caller, exists := helper.GatewayCaller(ctx)
	if !exists {
		helper.SendErrorDefault(ctx, http.StatusUnauthorized, localizer)
		return
	}

	request := SaveFoodRequest{}
	if err := ctx.BindJSON(&request); err != nil {
		helper.SendError(ctx, http.StatusBadRequest, err.Error())
		return
	}
	if messageID := validateFoodRequest(request); messageID != "" {
		helper.SendError(ctx, http.StatusBadRequest, localizer.MustLocalize(&i18n.LocalizeConfig{MessageID: messageID}))
		return
	}
	request.Name = strings.TrimSpace(request.Name)
	roundFoodMacros(&request)

	food, err := ownFood(caller.ID, id)
	if err != nil {
		if errors.Is(err, gorm.ErrRecordNotFound) {
			helper.SendErrorDefault(ctx, http.StatusNotFound, localizer)
			return
		}
		helper.SendErrorDefault(ctx, http.StatusInternalServerError, localizer)
		return
	}

	taken, err := ownFoodNameTaken(caller.ID, request.Name, food.ID)
	if err != nil {
		helper.SendErrorDefault(ctx, http.StatusInternalServerError, localizer)
		return
	}
	if taken {
		helper.SendError(ctx, http.StatusBadRequest, localizer.MustLocalize(&i18n.LocalizeConfig{MessageID: "alreadyExists"}))
		return
	}

	food.Name = request.Name
	food.Calories = request.Calories
	food.Protein = request.Protein
	food.Carbs = request.Carbs
	food.Fat = request.Fat
	food.Fiber = request.Fiber
	if err := db.Save(food).Error; err != nil {
		helper.SendErrorDefault(ctx, http.StatusInternalServerError, localizer)
		return
	}

	helper.SendSuccess(ctx, ConvertFoodsToResponse(food))
}

// DeleteFoodHandler exclui um alimento da biblioteca pessoal do usuário.
// @Summary Exclui um alimento próprio
// @Description Exclusão lógica; refeições antigas continuam exibindo o alimento.
// @Tags Dieta
// @Produce json
// @Param id query int true "ID do alimento"
// @Success 200 {object} FoodResponse
// @Failure 401 {object} helper.ErrorResponse
// @Failure 404 {object} helper.ErrorResponse
// @Router /diet/meal/food [delete]
func DeleteFoodHandler(ctx *gin.Context) {
	id := ctx.Query("id")
	getI18n, _ := ctx.Get("i18n")
	localizer := getI18n.(*i18n.Localizer)

	if id == "" {
		helper.SendError(ctx, http.StatusBadRequest, helper.ErrParamIsRequired("id", "query param").Error())
		return
	}

	caller, exists := helper.GatewayCaller(ctx)
	if !exists {
		helper.SendErrorDefault(ctx, http.StatusUnauthorized, localizer)
		return
	}

	food, err := ownFood(caller.ID, id)
	if err != nil {
		if errors.Is(err, gorm.ErrRecordNotFound) {
			helper.SendErrorDefault(ctx, http.StatusNotFound, localizer)
			return
		}
		helper.SendErrorDefault(ctx, http.StatusInternalServerError, localizer)
		return
	}

	if err := db.Delete(food).Error; err != nil {
		helper.SendErrorDefault(ctx, http.StatusInternalServerError, localizer)
		return
	}

	helper.SendSuccess(ctx, ConvertFoodsToResponse(food))
}
